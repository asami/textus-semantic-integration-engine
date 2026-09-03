#!/usr/bin/env python3

"""Static executable specification for packaged-CAR --prebuilt admission."""

import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path


COORDINATE = "org.jsoup:jsoup:1.18.1"
REQUIRED_INPUTS = (
    "TEXTUS_SIE_PREBUILT_WAREHOUSE",
    "TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE",
    "TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE",
    "TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE_SHA256",
    "TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE",
    "TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE_SHA256",
    "TEXTUS_SIE_PREBUILT_SIE_CAR_SHA256",
    "TEXTUS_SIE_PREBUILT_SCRAPER_CAR_SHA256",
    "TEXTUS_SIE_PREBUILT_BOK_CAR_SHA256",
    "TEXTUS_SIE_PREBUILT_BOK_SAR_SHA256",
    "TEXTUS_SIE_PREBUILT_BOK_FIXTURE_MANIFEST_SHA256",
)
FORBIDDEN_PREPARATION = (
    'publish_car "$PROJECT_ROOT"',
    'publish_car "$SCRAPER_ROOT"',
    'publish_car "$BOK_ROOT"',
    '"$PROJECT_ROOT/scripts/update-runtime-classpath.sh"',
    '"$PROJECT_ROOT/scripts/demo/prepare-runtime-dev-bundle.py"',
)


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)


def _sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _legacy_preparation_block(lifecycle: str) -> str:
    compose_export = lifecycle.index("export COMPOSE_FILE=")
    start = lifecycle.index('if [[ "$mode" == "legacy" ]];', compose_export)
    end = lifecycle.index("export TEXTUS_SIE_RUNTIME_DEV_BUNDLE=", start)
    return lifecycle[start:end]


def _verify_static_contract(lifecycle: str) -> None:
    # Given the sealed prebuilt lifecycle source.
    # When the executable specification reads its preflight contract.
    # Then it requires sealed admission before Docker ownership checks.
    _require('0)\n    WAREHOUSE="${TEXTUS_SIE_WAREHOUSE:-$HOME/.cncf/local}"' in lifecycle,
             "Zero-argument legacy warehouse entrypoint is not preserved.")
    _require('1)\n    if [[ "$1" != "--prebuilt" ]]' in lifecycle,
             "--prebuilt is not the only accepted non-default argument.")
    _require('*)\n    usage\n    exit 1' in lifecycle,
             "Additional positional arguments are not rejected.")
    for input_name in REQUIRED_INPUTS:
        _require(f"require_prebuilt_input {input_name}" in lifecycle,
                 f"Missing explicit --prebuilt input: {input_name}")
    _require("TEXTUS_SIE_PREBUILT_LAUNCHER_WAREHOUSE" not in lifecycle,
             "Obsolete launcher warehouse input remains in the lifecycle.")

    for requirement in (
        'runtime_bundle="$(canonicalize_existing_path "$runtime_bundle")"',
        'runtime_bundle="$(validate_prebuilt_input_root TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE "$runtime_bundle")"',
        "target/cncf.d/runtime-classpath.txt",
        '"$runtime_bundle/component.d"',
        'validate_sha256 "textus-bok-codex SAR"',
        'cmp -s "$warehouse_car" "$bundle_car"',
        'paths_overlap "$runtime_bundle" "$targetroot"',
        'reject_prebuilt_source_target_artifact "runtime classpath" "$runtime_classpath"',
        "require_runtime_bundle_containment() {",
        'require_runtime_bundle_containment "runtime classpath" "$runtime_classpath"',
        'require_runtime_bundle_containment "component directory" "$component_directory"',
        'require_runtime_bundle_containment "$artifact_name bundled CAR" "$bundle_car"',
        'require_runtime_bundle_containment "textus-bok-codex SAR" "$WAREHOUSE_SAR"',
        "validate_prebuilt_runtime_classpath_entries() {",
        "validate_prebuilt_runtime_fixture() {",
        "Invalid prebuilt runtime classpath entry:",
        "Prebuilt runtime classpath entry is a symbolic link:",
        "bok-fixture-manifest.json",
        "Prebuilt BoK fixture root is a symbolic link.",
        "Prebuilt BoK fixture entry list does not exactly seal fixture contents.",
    ):
        _require(requirement in lifecycle,
                 f"Existing prebuilt runtime admission is missing {requirement!r}.")

    for requirement in (
        "validate_prebuilt_input_root() {",
        "validate_prebuilt_input_sha256() {",
        "validate_prebuilt_launcher_closure() {",
        "validate_prebuilt_component_dependency_cache() {",
        "sealed-launcher.json",
        "component-dependency-cache.json",
        "TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE_SHA256",
        "TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE_SHA256",
        '"$HOME/.cncf/local" "$HOME/.cache/coursier" "$HOME/Library/Caches/Coursier/v1"',
        "paths_overlap() {",
        "must not overlap a source checkout",
        "must not overlap a source target output",
        "!entries.empty?",
        COORDINATE,
        "Component dependency cache entry escapes its root.",
        "Component dependency cache entry is a symbolic link.",
        "Unlisted component dependency cache file.",
        "Component dependency cache entry list does not exactly seal cache contents.",
        "Sealed launcher executable escapes its root.",
        "Invalid prebuilt warehouse CAR metadata component.",
        "Prebuilt warehouse CAR escapes task-private warehouse CAR hierarchy:",
    ):
        _require(requirement in lifecycle,
                 f"Sealed prebuilt admission is missing {requirement!r}.")
    preflight = lifecycle.index("  validate_prebuilt_runtime", lifecycle.index("# --prebuilt"))
    closure = lifecycle.index("  validate_prebuilt_launcher_closure", preflight)
    cache = lifecycle.index("  validate_prebuilt_component_dependency_cache", closure)
    docker_state = lifecycle.index("docker compose --profile server ps -aq cncf")
    _require(preflight < closure < cache < docker_state,
             "C3 sealed-input admission does not precede Docker ownership checks.")
    _require(
        lifecycle.index('WAREHOUSE="$(validate_prebuilt_input_root TEXTUS_SIE_PREBUILT_WAREHOUSE "$WAREHOUSE")"')
        < lifecycle.index('warehouse_car="$(car_warehouse_path "$component")"'),
        "Prebuilt warehouse root is not sealed before CAR derivation.",
    )
    _require(
        lifecycle.index('runtime_bundle="$(validate_prebuilt_input_root TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE "$runtime_bundle")"')
        < lifecycle.index('if [[ ! -f "$runtime_bundle/target/cncf.d/runtime-classpath.txt" || ! -d "$runtime_bundle/component.d" ]]'),
        "Prebuilt runtime bundle is not sealed before bundle consumption.",
    )

    legacy_block = _legacy_preparation_block(lifecycle)
    for command in FORBIDDEN_PREPARATION:
        _require(command in legacy_block,
                 f"Legacy preparation is missing: {command}")
        _require(lifecycle.count(command) == 1,
                 f"Preparation command can occur outside the legacy branch: {command}")
    _require('for _ in $(seq 1 360); do' in lifecycle,
             "Packaged runtime readiness observation budget is not 360 seconds.")
    _require("runtime=prebuilt-packaged-only" in lifecycle,
             "Distinct prebuilt packaged-only runtime marker is absent.")
    _require("SIE_PREBUILT_PACKAGED_ONLY_OK" in lifecycle,
             "Distinct prebuilt success marker is absent.")


def _verify_runtime_readiness_contract(lifecycle: str) -> None:
    # Given a packaged runtime that may host multiple Web applications.
    # When the lifecycle establishes readiness and later proves owned cleanup.
    # Then both generic lifecycle gates use the stable OpenAPI endpoint, not /web.
    openapi_probe = 'curl -fsS "$BASE_URL/openapi.json" >/dev/null 2>&1'
    web_probe = 'curl -fsS "$BASE_URL/web" >/dev/null 2>&1'
    _require(lifecycle.count(openapi_probe) == 2,
             "Packaged lifecycle must use /openapi.json for exactly readiness and cleanup gates.")
    _require(web_probe not in lifecycle,
             "Packaged lifecycle must not use /web as a generic readiness or cleanup gate.")

    readiness = lifecycle.index(openapi_probe, lifecycle.index("wait_for_server() {"))
    functional_probe = lifecycle.index('"$PROJECT_ROOT/scripts/demo/probe-packaged-car-routes.py"')
    _require(readiness < functional_probe,
             "OpenAPI readiness must precede packaged route, MCP, help, and OpenAPI probing.")

    owned_cleanup = lifecycle.index(
        "docker compose --profile server rm -sf cncf >/dev/null",
        lifecycle.index("provider_state_owned=\"false\""),
    )
    post_cleanup = lifecycle.rindex(openapi_probe)
    _require(owned_cleanup < post_cleanup,
             "OpenAPI non-response assertion must follow owned-container cleanup.")


def _verify_sidecar_startup_contract(projectroot: Path, lifecycle: str) -> None:
    # Given the packaged-CAR full-stack startup and prebuilt lifecycle sources.
    # When the executable specification reads their Compose sidecar contract.
    # Then prebuilt startup replaces reusable sidecars before the packaged stack starts.
    startup = (projectroot / "docker/ks-14/scripts/start-full-stack.sh").read_text()
    stages = (
        "docker compose --profile server up -d --build cncf fuseki",
        "docker compose --profile server up -d --build init-fuseki",
        "docker compose --profile server up -d --build sie-embedding",
    )
    positions = []
    for stage in stages:
        _require(startup.count(stage) == 1,
                 f"Packaged-CAR sidecar startup stage is missing or duplicated: {stage}")
        positions.append(startup.index(stage))
    _require(positions == sorted(positions),
             "Packaged-CAR sidecar startup stages are not dependency ordered.")
    _require(
        "docker compose --profile server up -d --build fuseki init-fuseki sie-embedding cncf" not in startup,
        "One-shot aggregate packaged-CAR sidecar startup remains.",
    )

    preparation_start = lifecycle.index("prepare_prebuilt_sidecars() {")
    preparation_end = lifecycle.index("\n}", preparation_start) + 2
    preparation = lifecycle[preparation_start:preparation_end]
    sidecar_removal = "docker compose --profile server rm -sf fuseki init-fuseki sie-embedding"
    _require(preparation.count(sidecar_removal) == 1,
             "Prebuilt sidecar preparation must remove exactly the reusable provider services.")

    prebuilt_admission = lifecycle.index("  validate_prebuilt_component_dependency_cache")
    prebuilt_environment = lifecycle.index(
        '  export TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE="$prebuilt_component_dependency_cache"'
    )
    prebuilt_preparation = (
        'if [[ "$mode" == "prebuilt" ]]; then\n'
        '  packaged_stack_started="true"\n'
        "  prepare_prebuilt_sidecars\n"
        "fi"
    )
    preparation_call = lifecycle.index(prebuilt_preparation)
    start_full_stack = lifecycle.index('if "$SCRIPT_DIR/start-full-stack.sh"; then')
    _require(prebuilt_admission < prebuilt_environment < preparation_call < start_full_stack,
             "Prebuilt sidecar preparation must follow admission and environment setup before startup.")

    cleanup_restore = lifecycle.index('if [[ "$packaged_stack_started" == "true" ]]; then')
    cleanup_trap = lifecycle.index("trap cleanup EXIT")
    _require(cleanup_restore < cleanup_trap < preparation_call,
             "Prebuilt sidecar preparation is not covered by reusable-store cleanup.")


def _verify_prebuilt_compose_contract(projectroot: Path, lifecycle: str) -> None:
    # Given the prebuilt compose override and lifecycle source.
    # When the executable specification inspects their mounted runtime command.
    # Then the direct sealed launcher and offline cache are the only runtime inputs.
    compose = (projectroot / "docker/ks-14/docker-compose.prebuilt-launcher.yml").read_text()
    compose_append = (
        'if [[ "$mode" == "prebuilt" ]]; then\n'
        '  export COMPOSE_FILE="$COMPOSE_FILE:$KS14_DIR/docker-compose.prebuilt-launcher.yml"\n'
        "fi"
    )
    _require(compose_append in lifecycle,
             "Prebuilt mode does not append its sealed-launcher compose override.")
    service_headers = [
        line.strip() for line in compose.splitlines()
        if line.startswith("  ") and not line.startswith("    ") and line.strip().endswith(":")
    ]
    _require(service_headers == ["cncf:"],
             "Prebuilt launcher compose override must override only the CNCF service.")
    for mount in (
        "${TEXTUS_SIE_RUNTIME_DEV_BUNDLE}:/workspace/runtime-dev:ro",
        "${TEXTUS_SIE_RUNTIME_DEV_BUNDLE}/bok-fixture:/workspace/bok-fixture:ro",
        "${TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE}:/workspace/prebuilt-launcher:ro",
        "${TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE}:/workspace/prebuilt-component-dependencies:ro",
    ):
        _require(mount in compose, f"Required read-only sealed input is not mounted: {mount}")
    _require("volumes: !override" in compose,
             "Prebuilt compose must replace inherited source-fixture mounts.")
    for requirement in (
        "test -f /workspace/prebuilt-launcher/sealed-launcher.json",
        "test -x /workspace/prebuilt-launcher/bin/cncf",
        "test -f /workspace/prebuilt-component-dependencies/component-dependency-cache.json",
        "test -d /workspace/prebuilt-component-dependencies/cache",
        "exec /workspace/prebuilt-launcher/bin/cncf",
        "--runtime-bundle-dir /workspace/runtime-dev",
        "--textus.repository.dir=component-dir:/workspace/runtime-dev/component.d",
        "--textus.component.dependencies.cache.dir=/workspace/prebuilt-component-dependencies/cache",
        "--textus.component.dependencies.offline=true",
        "server",
        "--no-project-classpath",
    ):
        _require(requirement in compose,
                 f"Sealed compose runtime is missing {requirement!r}.")
    for forbidden in (
        "cs install",
        "--channel",
        "repository/ivy2",
        "sbt",
        "https://",
        "~/.cncf/local",
        "$PROJECT_ROOT",
        "--runtime-dev-dir",
        "TEXTUS_BOK_FIXTURE_ROOT",
    ):
        _require(forbidden not in compose,
                 f"Forbidden prebuilt runtime fallback remains in compose override: {forbidden}")
    _verify_resolved_prebuilt_compose_topology(projectroot)


def _write_project_descriptor(
    root: Path,
    module: str,
    namespace: str = "org.simplemodeling.textus",
) -> None:
    root.mkdir(exist_ok=True)
    (root / "project.yaml").write_text(
        "project:\n"
        f"  namespace: {namespace}\n"
        "  component:\n"
        "    version: 0.2.0-SNAPSHOT\n"
        "warehouse:\n"
        "  repository_artifacts:\n"
        "    modules:\n"
        f"      - {module}\n"
    )


def _write_sealed_launcher(root: Path, malformed: bool = False) -> tuple[Path, str]:
    executable = root / "bin/cncf"
    executable.parent.mkdir(parents=True)
    executable.write_text(
        "#!/bin/sh\n"
        "if [ \"${1:-}\" = \"--help\" ]; then\n"
        "  printf '%s\\n' 'sealed SIE fixture help'\n"
        "  exit 0\n"
        "fi\n"
        "printf '%s\\n' 'expected --help' >&2\n"
        "exit 2\n"
    )
    executable.chmod(0o755)
    manifest = {
        "executable": "bin/cncf",
        "schemaVersion": 1,
        "sha256": _sha256(executable),
    }
    if malformed:
        manifest["schemaVersion"] = 2
    manifest_path = root / "sealed-launcher.json"
    manifest_path.write_text(json.dumps(manifest, separators=(",", ":")) + "\n")
    return root, _sha256(manifest_path)


def _write_component_cache(
    root: Path,
    traversal: bool = False,
    missing_listed_metadata: bool = False,
    unlisted_extra: bool = False,
) -> tuple[Path, str]:
    archive = root / "cache/https/repository.example/org/jsoup/jsoup/1.18.1/jsoup-1.18.1.jar"
    archive.parent.mkdir(parents=True)
    archive.write_bytes(b"jsoup fixture\n")
    metadata = archive.with_suffix(".pom")
    metadata.write_bytes(b"jsoup metadata fixture\n")
    relative_path = "../outside" if traversal else str(archive.relative_to(root))
    manifest = {
        "coordinates": [COORDINATE],
        "entries": sorted(
            [
                {"path": relative_path, "sha256": _sha256(archive)},
                {"path": str(metadata.relative_to(root)), "sha256": _sha256(metadata)},
            ],
            key=lambda entry: entry["path"],
        ),
        "schemaVersion": 1,
    }
    manifest_path = root / "component-dependency-cache.json"
    manifest_path.write_text(json.dumps(manifest, separators=(",", ":")) + "\n")
    if missing_listed_metadata:
        metadata.unlink()
    if unlisted_extra:
        (archive.parent / "unlisted-metadata.properties").write_text("extra fixture\n")
    return root, _sha256(manifest_path)


def _write_bok_fixture(root: Path) -> str:
    fixture = root / "bok-fixture"
    knowledge_source = fixture / "metadata/cncf/knowledge-source.json"
    knowledge_source.parent.mkdir(parents=True)
    knowledge_source.write_text("{}\n")
    entries = [{"path": "metadata/cncf/knowledge-source.json", "sha256": _sha256(knowledge_source)}]
    manifest_path = root / "bok-fixture-manifest.json"
    manifest_path.write_text(
        json.dumps({"entries": entries, "schemaVersion": 1}, separators=(",", ":")) + "\n"
    )
    return _sha256(manifest_path)


def _write_prebuilt_fixture(
    root: Path,
    malformed_launcher: bool = False,
    traversal_cache: bool = False,
    missing_listed_metadata: bool = False,
    unlisted_cache_file: bool = False,
    runtime_classpath_entry: str | None = None,
) -> dict[str, str]:
    projectroot = root / "textus-semantic-integration-engine"
    scraperroot = root / "textus-scraper"
    bokroot = root / "textus-bok"
    _write_project_descriptor(projectroot, "textus-semantic-integration-engine")
    _write_project_descriptor(scraperroot, "textus-scraper")
    _write_project_descriptor(bokroot, "textus-bok")
    warehouse = root / "warehouse"
    runtime_bundle = root / "runtime-bundle"
    runtime_classpath = runtime_bundle / "target/cncf.d/runtime-classpath.txt"
    runtime_classpath.parent.mkdir(parents=True)
    libjar = runtime_bundle / "lib/000-goldenport-cncf_3-fixture.jar"
    libjar.parent.mkdir()
    libjar.write_bytes(b"runtime classpath fixture\n")
    runtime_classpath.write_text(
        f"{runtime_classpath_entry or '/workspace/runtime-dev/lib/000-goldenport-cncf_3-fixture.jar'}\n"
    )
    component_directory = runtime_bundle / "component.d"
    component_directory.mkdir()
    checksums: dict[str, str] = {}
    for module, environment_name in (
        ("textus-semantic-integration-engine", "TEXTUS_SIE_PREBUILT_SIE_CAR_SHA256"),
        ("textus-scraper", "TEXTUS_SIE_PREBUILT_SCRAPER_CAR_SHA256"),
        ("textus-bok", "TEXTUS_SIE_PREBUILT_BOK_CAR_SHA256"),
    ):
        car = (
            warehouse / "repository/car/org/simplemodeling/textus" / module
            / "0.2.0-SNAPSHOT" / f"{module}-0.2.0-SNAPSHOT.car"
        )
        car.parent.mkdir(parents=True)
        car.write_bytes(f"{module} fixture\n".encode())
        shutil.copyfile(car, component_directory / car.name)
        checksums[environment_name] = _sha256(car)
    sar = runtime_bundle / "textus-bok-codex-0.1.0-SNAPSHOT.sar"
    sar.write_bytes(b"SAR fixture\n")
    bok_fixture_manifest_sha256 = _write_bok_fixture(runtime_bundle)

    closure, closure_sha256 = _write_sealed_launcher(root / "sealed-launcher", malformed_launcher)
    cache, cache_sha256 = _write_component_cache(
        root / "component-cache",
        traversal_cache,
        missing_listed_metadata,
        unlisted_cache_file,
    )
    return {
        "TEXTUS_SIE_PREBUILT_WAREHOUSE": str(warehouse),
        "TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE": str(runtime_bundle),
        "TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE": str(closure),
        "TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE_SHA256": closure_sha256,
        "TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE": str(cache),
        "TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE_SHA256": cache_sha256,
        "TEXTUS_SIE_PREBUILT_BOK_SAR_SHA256": _sha256(sar),
        "TEXTUS_SIE_PREBUILT_BOK_FIXTURE_MANIFEST_SHA256": bok_fixture_manifest_sha256,
        "TEXTUS_SCRAPER_ROOT": str(scraperroot),
        "TEXTUS_BOK_ROOT": str(bokroot),
        **checksums,
    }


def _verify_resolved_prebuilt_compose_topology(projectroot: Path) -> None:
    # Given sealed prebuilt inputs and the three Compose layers used by --prebuilt.
    # When Docker Compose resolves their merged configuration without creating containers.
    # Then /workspace/bok-fixture is mounted only from the sealed runtime-bundle child.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root))
        environment["TEXTUS_SIE_RUNTIME_DEV_BUNDLE"] = environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"]
        completed = subprocess.run(
            [
                "docker", "compose", "--profile", "server",
                "-f", "docker-compose.yml",
                "-f", "docker-compose.packaged.yml",
                "-f", "docker-compose.prebuilt-launcher.yml",
                "config", "--format", "json",
            ],
            cwd=projectroot / "docker/ks-14",
            env=environment,
            capture_output=True,
            text=True,
            timeout=10,
            check=False,
        )
        output = completed.stdout + completed.stderr
        _require(completed.returncode == 0,
                 f"Prebuilt Compose topology could not be resolved without runtime: {output}")
        configuration = json.loads(completed.stdout)
        volumes = configuration["services"]["cncf"]["volumes"]
        mounts = {
            volume["target"]: Path(volume["source"]).resolve()
            for volume in volumes
            if volume.get("type") == "bind"
        }
        expected_fixture = (Path(environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"]) / "bok-fixture").resolve()
        source_bok_root = Path(environment["TEXTUS_BOK_ROOT"]).resolve()
        _require(mounts.get("/workspace/bok-fixture") == expected_fixture,
                 f"Resolved prebuilt BoK fixture mount is not bundle-contained: {mounts}")
        _require(
            all(not str(source).startswith(str(source_bok_root)) for source in mounts.values()),
            f"Resolved prebuilt Compose still mounts the BoK source checkout: {mounts}",
        )


def _copy_lifecycle_fixture(root: Path, lifecycle_path: Path) -> Path:
    target = root / "textus-semantic-integration-engine/docker/ks-14/scripts/run-packaged-car-mcp-demo.sh"
    target.parent.mkdir(parents=True)
    shutil.copyfile(lifecycle_path, target)
    target.chmod(0o755)
    return target


def _replace_with_outbound_symlink(link: Path, root: Path) -> None:
    external = root / "outside-runtime-inputs" / link.name
    external.parent.mkdir(parents=True, exist_ok=True)
    if link.is_dir():
        shutil.copytree(link, external)
        shutil.rmtree(link)
    else:
        shutil.copyfile(link, external)
        link.unlink()
    link.symlink_to(external)


def _run_preflight(script: Path, environment: dict[str, str]) -> str:
    completed = subprocess.run(
        ["bash", str(script), "--prebuilt"],
        cwd=script.parents[3],
        env=environment,
        capture_output=True,
        text=True,
        timeout=10,
        check=False,
    )
    output = completed.stdout + completed.stderr
    _require(completed.returncode != 0, f"Fixture unexpectedly reached runtime: {output}")
    _require("docker compose" not in output, f"Fixture reached Docker before preflight failed: {output}")
    _require("SIE_PACKAGED_CAR_MCP_OK" not in output, f"Fixture emitted a success marker: {output}")
    return output


def _verify_missing_input_fails_before_runtime(projectroot: Path, lifecycle_path: Path) -> None:
    # Given a --prebuilt invocation with every explicit sealed input removed.
    # When lifecycle preflight begins.
    # Then it rejects the missing warehouse before any runtime success marker.
    environment = os.environ.copy()
    for input_name in REQUIRED_INPUTS:
        environment.pop(input_name, None)
    completed = subprocess.run(
        ["bash", str(lifecycle_path), "--prebuilt"],
        cwd=projectroot,
        env=environment,
        capture_output=True,
        text=True,
        timeout=10,
        check=False,
    )
    output = completed.stdout + completed.stderr
    _require(completed.returncode != 0, f"Missing-input --prebuilt unexpectedly succeeded: {output}")
    _require("TEXTUS_SIE_PREBUILT_WAREHOUSE must be explicitly set" in output,
             f"Missing warehouse did not fail in --prebuilt preflight: {output}")
    _require("SIE_PACKAGED_CAR_MCP_OK" not in output,
             f"Missing-input preflight emitted a success marker: {output}")


def _verify_sealed_manifest_rejection(lifecycle_path: Path) -> None:
    # Given a task-private fixture with a malformed sealed launcher manifest.
    # When --prebuilt validates the launcher closure.
    # Then it rejects the manifest before Docker is reached.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root, malformed_launcher=True))
        output = _run_preflight(script, environment)
        _require("Invalid sealed launcher schema." in output,
                 f"Malformed launcher manifest was not rejected: {output}")


def _verify_runtime_classpath_symlink_rejection(lifecycle_path: Path) -> None:
    # Given a sealed runtime classpath symbolic link whose canonical target is outside the bundle.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root))
        _replace_with_outbound_symlink(
            Path(environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"])
            / "target/cncf.d/runtime-classpath.txt",
            root,
        )

        # When --prebuilt canonicalizes the runtime classpath.
        output = _run_preflight(script, environment)

        # Then it rejects the external canonical target before Docker ownership.
        _require("Prebuilt runtime classpath escapes runtime bundle" in output,
                 f"Outbound runtime classpath link was not rejected: {output}")


def _verify_external_runtime_classpath_entry_rejection(lifecycle_path: Path) -> None:
    # Given a runtime classpath entry outside the exact container lib mapping.
    # When --prebuilt admits every listed classpath entry before Docker ownership.
    # Then it rejects the malformed external entry before Docker is reached.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root, runtime_classpath_entry="/workspace/external.jar"))
        output = _run_preflight(script, environment)
        _require("Invalid prebuilt runtime classpath entry: /workspace/external.jar" in output,
                 f"External runtime classpath entry was not rejected: {output}")


def _verify_target_runtime_classpath_entry_rejection(lifecycle_path: Path) -> None:
    # Given a runtime classpath entry derived from the container target directory.
    # When --prebuilt admits every listed classpath entry before Docker ownership.
    # Then it rejects the target-derived entry before Docker is reached.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(
            _write_prebuilt_fixture(
                root,
                runtime_classpath_entry="/workspace/runtime-dev/target/classes/source-derived.jar",
            )
        )
        output = _run_preflight(script, environment)
        _require("Invalid prebuilt runtime classpath entry:" in output,
                 f"Target-derived runtime classpath entry was not rejected: {output}")


def _verify_runtime_lib_symlink_rejection(lifecycle_path: Path) -> None:
    # Given a listed runtime lib JAR symbolic link whose canonical target is outside the bundle.
    # When --prebuilt admits every listed classpath entry before Docker ownership.
    # Then it rejects the symlink before Docker is reached.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root))
        _replace_with_outbound_symlink(
            Path(environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"])
            / "lib/000-goldenport-cncf_3-fixture.jar",
            root,
        )
        output = _run_preflight(script, environment)
        _require("Prebuilt runtime classpath entry is a symbolic link:" in output,
                 f"Outbound runtime lib symlink was not rejected: {output}")


def _verify_component_directory_symlink_rejection(lifecycle_path: Path) -> None:
    # Given a sealed component directory symbolic link whose canonical target is outside the bundle.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root))
        _replace_with_outbound_symlink(
            Path(environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"]) / "component.d",
            root,
        )

        # When --prebuilt canonicalizes the component directory.
        output = _run_preflight(script, environment)

        # Then it rejects the external canonical target before Docker ownership.
        _require("Prebuilt component directory escapes runtime bundle" in output,
                 f"Outbound component directory link was not rejected: {output}")


def _verify_bundled_car_symlink_rejection(lifecycle_path: Path) -> None:
    # Given a sealed bundled CAR symbolic link whose canonical target is outside the bundle.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root))
        _replace_with_outbound_symlink(
            Path(environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"])
            / "component.d/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car",
            root,
        )

        # When --prebuilt canonicalizes the bundled CAR before its checksum admission.
        output = _run_preflight(script, environment)

        # Then it rejects the external canonical target before Docker ownership.
        _require("Prebuilt textus-semantic-integration-engine bundled CAR escapes runtime bundle" in output,
                 f"Outbound bundled CAR link was not rejected: {output}")


def _verify_bundled_sar_symlink_rejection(lifecycle_path: Path) -> None:
    # Given a sealed bundled SAR symbolic link whose canonical target is outside the bundle.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root))
        _replace_with_outbound_symlink(
            Path(environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"])
            / "textus-bok-codex-0.1.0-SNAPSHOT.sar",
            root,
        )

        # When --prebuilt canonicalizes the bundled SAR before its checksum admission.
        output = _run_preflight(script, environment)

        # Then it rejects the external canonical target before Docker ownership.
        _require("Prebuilt textus-bok-codex SAR escapes runtime bundle" in output,
                 f"Outbound bundled SAR link was not rejected: {output}")


def _verify_cache_traversal_rejection(lifecycle_path: Path) -> None:
    # Given a cache manifest whose listed path traverses outside cache/.
    # When --prebuilt validates the component dependency cache.
    # Then it rejects traversal before Docker is reached.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root, traversal_cache=True))
        output = _run_preflight(script, environment)
        _require("Invalid component dependency cache entry path." in output,
                 f"Traversing component-cache manifest entry was not rejected: {output}")


def _verify_missing_listed_cache_metadata_rejection(lifecycle_path: Path) -> None:
    # Given a cache manifest that lists jsoup metadata removed from the cache.
    # When --prebuilt verifies every listed cache entry.
    # Then it rejects the missing metadata before Docker is reached.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root, missing_listed_metadata=True))
        output = _run_preflight(script, environment)
        _require("Listed component dependency cache entry is missing." in output,
                 f"Missing listed cache metadata was not rejected: {output}")


def _verify_unlisted_cache_file_rejection(lifecycle_path: Path) -> None:
    # Given a cache directory with an extra unlisted metadata file.
    # When --prebuilt enumerates the sealed cache contents.
    # Then it rejects the extra file before Docker is reached.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root, unlisted_cache_file=True))
        output = _run_preflight(script, environment)
        _require("Unlisted component dependency cache file." in output,
                 f"Unlisted cache file was not rejected: {output}")


def _verify_bok_fixture_rejection(lifecycle_path: Path) -> None:
    # Given malformed, missing, and escaping bundle-contained BoK fixture variants.
    # When --prebuilt validates the fixture manifest and sealed fixture tree.
    # Then it rejects each variant before Docker is reached.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root))
        manifest = Path(environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"]) / "bok-fixture-manifest.json"
        manifest.write_text("{}\n")
        environment["TEXTUS_SIE_PREBUILT_BOK_FIXTURE_MANIFEST_SHA256"] = _sha256(manifest)
        output = _run_preflight(script, environment)
        _require("Invalid prebuilt BoK fixture manifest shape." in output,
                 f"Malformed prebuilt BoK fixture manifest was not rejected: {output}")

    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root))
        knowledge_source = (
            Path(environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"])
            / "bok-fixture/metadata/cncf/knowledge-source.json"
        )
        knowledge_source.unlink()
        output = _run_preflight(script, environment)
        _require("Listed prebuilt BoK fixture entry is missing." in output,
                 f"Missing prebuilt BoK fixture entry was not rejected: {output}")

    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root))
        _replace_with_outbound_symlink(
            Path(environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"]) / "bok-fixture",
            root,
        )
        output = _run_preflight(script, environment)
        _require("Prebuilt BoK fixture root is a symbolic link." in output,
                 f"Escaping prebuilt BoK fixture root was not rejected: {output}")


def _verify_warehouse_source_overlap_rejection(lifecycle_path: Path) -> None:
    for variant, suffix, expected in (
        ("source checkout", "", "must not overlap a source checkout"),
        ("source target output", "target", "must not overlap a source target output"),
    ):
        # Given a prebuilt warehouse rooted in a source checkout or its target output.
        # When --prebuilt seals the warehouse root before CAR derivation.
        # Then it rejects that source overlap before Docker is reached.
        with tempfile.TemporaryDirectory() as temporary_directory:
            root = Path(temporary_directory)
            script = _copy_lifecycle_fixture(root, lifecycle_path)
            environment = os.environ.copy()
            environment.update(_write_prebuilt_fixture(root))
            source_root = Path(environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"]).parent / "textus-semantic-integration-engine"
            warehouse = source_root / suffix
            warehouse.mkdir(exist_ok=True)
            environment["TEXTUS_SIE_PREBUILT_WAREHOUSE"] = str(warehouse)
            output = _run_preflight(script, environment)
            _require(expected in output,
                     f"Warehouse {variant} overlap was not rejected before CAR derivation: {output}")


def _verify_runtime_bundle_shared_root_rejection(lifecycle_path: Path) -> None:
    # Given a prebuilt runtime bundle nested below the default shared warehouse root.
    # When --prebuilt seals the runtime bundle before examining bundle contents.
    # Then it rejects the shared-root bundle before Docker ownership is reached.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root))
        shared_root = root / "home/.cncf/local"
        shared_root.parent.mkdir(parents=True)
        runtime_bundle = Path(environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"])
        shutil.move(str(runtime_bundle), shared_root / "runtime-bundle")
        environment["HOME"] = str(root / "home")
        environment["TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"] = str(shared_root / "runtime-bundle")
        output = _run_preflight(script, environment)
        _require("TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE must be distinct from a default shared warehouse or cache root." in output,
                 f"Shared-root runtime bundle was not rejected before bundle consumption: {output}")


def _verify_warehouse_metadata_traversal_rejection(lifecycle_path: Path) -> None:
    # Given component metadata with a traversal module and a reachable external artifact.
    # When --prebuilt derives its warehouse CAR candidate before checksum comparison.
    # Then it rejects the metadata without reading the external artifact or reaching Docker.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root))
        project_root = root / "textus-semantic-integration-engine"
        _write_project_descriptor(
            project_root,
            "textus-semantic-integration-engine",
            namespace="../../../outside",
        )
        external_artifact = root / (
            "outside/textus-semantic-integration-engine/0.2.0-SNAPSHOT/"
            "textus-semantic-integration-engine-0.2.0-SNAPSHOT.car"
        )
        external_artifact.parent.mkdir(parents=True)
        external_artifact.write_bytes(b"external CAR fixture\n")
        output = _run_preflight(script, environment)
        _require("Invalid prebuilt warehouse CAR metadata component." in output,
                 f"Traversing warehouse metadata was not rejected before checksum comparison: {output}")
        _require(str(external_artifact) not in output,
                 f"Traversing warehouse metadata reached the external artifact: {output}")


def _verify_broad_parent_source_overlap_rejection(lifecycle_path: Path) -> None:
    for input_name in (
        "TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE",
        "TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE",
    ):
        # Given a broad input parent that contains a source checkout.
        # When --prebuilt canonicalizes the sealed launcher or cache root.
        # Then it rejects the ancestor overlap before Docker is reached.
        with tempfile.TemporaryDirectory() as temporary_directory:
            root = Path(temporary_directory)
            script = _copy_lifecycle_fixture(root, lifecycle_path)
            environment = os.environ.copy()
            environment.update(_write_prebuilt_fixture(root))
            environment[input_name] = str(root)
            output = _run_preflight(script, environment)
            _require("must not overlap a source checkout" in output,
                     f"Broad parent {input_name} was not rejected: {output}")


def _verify_group_qualified_sie_reaches_scraper_admission(lifecycle_path: Path) -> None:
    # Given canonical group-qualified SIE, Scraper, and BoK fixture descriptors.
    # When --prebuilt admits the SIE CAR before the Scraper CAR is removed.
    # Then it reaches the canonical Scraper admission path rather than a groupless alias.
    with tempfile.TemporaryDirectory() as temporary_directory:
        root = Path(temporary_directory)
        script = _copy_lifecycle_fixture(root, lifecycle_path)
        environment = os.environ.copy()
        environment.update(_write_prebuilt_fixture(root))
        expected_scraper_car = Path(environment["TEXTUS_SIE_PREBUILT_WAREHOUSE"]) / (
            "repository/car/org/simplemodeling/textus/textus-scraper/0.2.0-SNAPSHOT/"
            "textus-scraper-0.2.0-SNAPSHOT.car"
        )
        expected_scraper_car.unlink()
        output = _run_preflight(script, environment)
        _require(str(expected_scraper_car) in output,
                 f"Canonical SIE fixture did not reach Scraper CAR admission: {output}")
        _require("repository/car/textus-semantic-integration-engine/" not in output,
                 f"Canonical SIE fixture attempted a groupless SIE CAR path: {output}")


def main() -> int:
    projectroot = Path(__file__).resolve().parents[2]
    lifecycle_path = projectroot / "docker/ks-14/scripts/run-packaged-car-mcp-demo.sh"
    try:
        lifecycle = lifecycle_path.read_text()
        _verify_static_contract(lifecycle)
        _verify_runtime_readiness_contract(lifecycle)
        _verify_sidecar_startup_contract(projectroot, lifecycle)
        _verify_prebuilt_compose_contract(projectroot, lifecycle)
        _verify_missing_input_fails_before_runtime(projectroot, lifecycle_path)
        _verify_sealed_manifest_rejection(lifecycle_path)
        _verify_runtime_classpath_symlink_rejection(lifecycle_path)
        _verify_external_runtime_classpath_entry_rejection(lifecycle_path)
        _verify_target_runtime_classpath_entry_rejection(lifecycle_path)
        _verify_runtime_lib_symlink_rejection(lifecycle_path)
        _verify_component_directory_symlink_rejection(lifecycle_path)
        _verify_bundled_car_symlink_rejection(lifecycle_path)
        _verify_bundled_sar_symlink_rejection(lifecycle_path)
        _verify_cache_traversal_rejection(lifecycle_path)
        _verify_missing_listed_cache_metadata_rejection(lifecycle_path)
        _verify_unlisted_cache_file_rejection(lifecycle_path)
        _verify_bok_fixture_rejection(lifecycle_path)
        _verify_warehouse_source_overlap_rejection(lifecycle_path)
        _verify_runtime_bundle_shared_root_rejection(lifecycle_path)
        _verify_warehouse_metadata_traversal_rejection(lifecycle_path)
        _verify_broad_parent_source_overlap_rejection(lifecycle_path)
        _verify_group_qualified_sie_reaches_scraper_admission(lifecycle_path)
    except (AssertionError, OSError, subprocess.SubprocessError, ValueError) as error:
        print(f"SIE_PREBUILT_PACKAGED_CONTRACT_FAILED: {error}", file=sys.stderr)
        return 1

    print("entrypoint=legacy-zero-argument prebuilt_inputs=sealed-explicit runtime=prebuilt-packaged-only")
    print("SIE_PREBUILT_PACKAGED_CONTRACT_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
