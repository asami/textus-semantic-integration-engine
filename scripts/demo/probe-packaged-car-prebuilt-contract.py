#!/usr/bin/env python3

"""Static executable specification for packaged-CAR --prebuilt admission."""

import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path


REQUIRED_INPUTS = (
    "TEXTUS_SIE_PREBUILT_WAREHOUSE",
    "TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE",
    "TEXTUS_SIE_PREBUILT_SIE_CAR_SHA256",
    "TEXTUS_SIE_PREBUILT_SCRAPER_CAR_SHA256",
    "TEXTUS_SIE_PREBUILT_BOK_CAR_SHA256",
    "TEXTUS_SIE_PREBUILT_BOK_SAR_SHA256",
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


def _legacy_preparation_block(lifecycle: str) -> str:
    compose_export = lifecycle.index('export COMPOSE_FILE=')
    start = lifecycle.index('if [[ "$mode" == "legacy" ]];', compose_export)
    end = lifecycle.index('export TEXTUS_SIE_RUNTIME_DEV_BUNDLE=', start)
    return lifecycle[start:end]


def _verify_static_contract(projectroot: Path, lifecycle: str) -> None:
    # Given a zero-argument invocation, the existing shared local warehouse default remains.
    _require('0)\n    WAREHOUSE="${TEXTUS_SIE_WAREHOUSE:-$HOME/.cncf/local}"' in lifecycle,
             "Zero-argument legacy warehouse entrypoint is not preserved.")
    _require('1)\n    if [[ "$1" != "--prebuilt" ]]' in lifecycle,
             "--prebuilt is not the only accepted non-default argument.")
    _require('*)\n    usage\n    exit 1' in lifecycle,
             "Additional positional arguments are not rejected.")

    # When --prebuilt is selected, every task-private artifact input is explicit.
    for input_name in REQUIRED_INPUTS:
        _require(f"require_prebuilt_input {input_name}" in lifecycle,
                 f"Missing explicit --prebuilt input: {input_name}")
    _require('"$HOME/.cncf/local"' in lifecycle,
             "Shared default warehouse rejection is absent.")
    _require('runtime_bundle="$(canonicalize_existing_path "$runtime_bundle")"' in lifecycle,
             "Prebuilt runtime bundle canonicalization is absent.")
    _require('targetroot="$(canonicalize_source_target_root "$component/target")"' in lifecycle,
             "Canonical source target root resolution is absent.")
    _require('path_is_within "$runtime_bundle" "$targetroot"' in lifecycle,
             "Resolved source-target containment comparison is absent.")
    _require('target/cncf.d/runtime-classpath.txt' in lifecycle,
             "Prebuilt runtime classpath requirement is absent.")
    _require('normalize_sha256() {' in lifecycle,
             "Portable SHA-256 normalization helper is absent.")
    _require("LC_ALL=C tr '[:upper:]' '[:lower:]'" in lifecycle,
             "Portable SHA-256 normalization is absent.")
    _require('${actual,,}' not in lifecycle and '${expected,,}' not in lifecycle,
             "Bash 4-only SHA-256 normalization remains in the lifecycle.")
    _require('normalize_sha256 "$actual"' in lifecycle
             and 'normalize_sha256 "$expected"' in lifecycle,
             "Case-insensitive SHA-256 comparison does not use portable normalization.")
    runtime_classpath_resolution = lifecycle.index(
        'runtime_classpath="$(canonicalize_existing_path "$runtime_bundle/target/cncf.d/runtime-classpath.txt")"'
    )
    runtime_classpath_gate = lifecycle.index(
        'reject_prebuilt_source_target_artifact "runtime classpath" "$runtime_classpath"'
    )
    artifact_acceptance = lifecycle.index('validate_sha256 "$artifact_name CAR"')
    _require(runtime_classpath_resolution < runtime_classpath_gate < artifact_acceptance,
             "Resolved runtime-classpath provenance is not rejected before CAR acceptance.")
    _require('"$runtime_bundle/component.d"' in lifecycle,
             "Prebuilt component directory requirement is absent.")
    _require('validate_sha256 "textus-bok-codex SAR"' in lifecycle,
             "Explicit BoK SAR checksum validation is absent.")
    for artifact, checksum in (
        ("textus-semantic-integration-engine", "TEXTUS_SIE_PREBUILT_SIE_CAR_SHA256"),
        ("textus-scraper", "TEXTUS_SIE_PREBUILT_SCRAPER_CAR_SHA256"),
        ("textus-bok", "TEXTUS_SIE_PREBUILT_BOK_CAR_SHA256"),
    ):
        _require(f'artifact_name="{artifact}"' in lifecycle,
                 f"Canonical prebuilt CAR name is absent: {artifact}")
        _require(f'expected_sha256="${checksum}"' in lifecycle,
                 f"Explicit checksum is not connected to {artifact}.")
    _require('cmp -s "$warehouse_car" "$bundle_car"' in lifecycle,
             "Warehouse and bundle CAR byte-equality validation is absent.")
    selector_lines = [line.strip() for line in lifecycle.splitlines()
                      if line.strip().startswith("car_selector=")]
    _require(len(selector_lines) == 1,
             "Terminal SIE selector assignment is missing or duplicated.")
    selector = selector_lines[0]
    _require('fetch("name")' not in selector,
             "Terminal SIE selector still reads project.name.")
    _require(
        'car_selector="textus-semantic-integration-engine:' in selector
        and 'data.fetch("project").fetch("component").fetch("version")' in selector,
        "Terminal SIE selector does not use the canonical artifact name and project.component.version.",
    )

    # Then artifact preparation is reachable only from the legacy branch, after
    # prebuilt validation and never as a fallback from --prebuilt.
    preflight = lifecycle.index('  validate_prebuilt_runtime', lifecycle.index('# --prebuilt'))
    docker_state = lifecycle.index('docker compose --profile server ps -aq cncf')
    _require(preflight < docker_state,
             "--prebuilt validation does not precede Docker ownership checks.")
    legacy_block = _legacy_preparation_block(lifecycle)
    for command in FORBIDDEN_PREPARATION:
        _require(command in legacy_block,
                 f"Legacy preparation is missing: {command}")
        _require(lifecycle.count(command) == 1,
                 f"Preparation command can occur outside the legacy branch: {command}")
    _require('runtime=prebuilt-packaged-only' in lifecycle,
             "Distinct prebuilt packaged-only runtime marker is absent.")
    _require('SIE_PREBUILT_PACKAGED_ONLY_OK' in lifecycle,
             "Distinct prebuilt success marker is absent.")


def _verify_missing_input_fails_before_runtime(projectroot: Path, lifecycle_path: Path) -> None:
    # Given every prebuilt input is absent from the environment.
    environment = os.environ.copy()
    for input_name in REQUIRED_INPUTS:
        environment.pop(input_name, None)
    # When the lifecycle is invoked in --prebuilt mode.
    completed = subprocess.run(
        ["bash", str(lifecycle_path), "--prebuilt"],
        cwd=projectroot,
        env=environment,
        capture_output=True,
        text=True,
        timeout=10,
        check=False,
    )
    # Then preflight fails before any runtime work can begin.
    output = completed.stdout + completed.stderr
    _require(completed.returncode != 0, f"Missing-input --prebuilt unexpectedly succeeded: {output}")
    _require("TEXTUS_SIE_PREBUILT_WAREHOUSE must be explicitly set" in output,
             f"Missing warehouse did not fail in --prebuilt preflight: {output}")
    _require("SIE_PACKAGED_CAR_MCP_OK" not in output,
             f"Missing-input preflight emitted a success marker: {output}")


def _verify_nested_runtime_classpath_alias_fails_before_runtime(lifecycle_path: Path) -> None:
    # Given a self-contained temporary source layout and a runtime classpath alias to its target output.
    with tempfile.TemporaryDirectory() as temporary_directory:
        temporary_root = Path(temporary_directory)
        fixture_projectroot = temporary_root / "textus-semantic-integration-engine"
        fixture_script = fixture_projectroot / "docker/ks-14/scripts/run-packaged-car-mcp-demo.sh"
        fixture_script.parent.mkdir(parents=True)
        shutil.copyfile(lifecycle_path, fixture_script)
        fixture_script.chmod(0o755)
        (fixture_projectroot / "project.yaml").write_text("project:\n  component:\n    version: 0.2.0-SNAPSHOT\n")
        scraper_root = temporary_root / "textus-scraper"
        scraper_root.mkdir()
        (scraper_root / "project.yaml").write_text("project: {}\n")
        bok_root = temporary_root / "textus-bok"
        bok_root.mkdir()
        (bok_root / "project.yaml").write_text("project: {}\n")
        bok_fixture = bok_root / "examples/bok-codex-sar/fixtures/metadata/cncf"
        bok_fixture.mkdir(parents=True)
        (bok_fixture / "knowledge-source.json").write_text("{}\n")
        warehouse = temporary_root / "warehouse"
        warehouse.mkdir()
        source_target = fixture_projectroot / "target"
        source_target.mkdir()
        source_classpath = source_target / "runtime-classpath.txt"
        source_classpath.write_text("source output\n")
        runtime_bundle = temporary_root / "runtime-bundle"
        runtime_classpath = runtime_bundle / "target/cncf.d/runtime-classpath.txt"
        runtime_classpath.parent.mkdir(parents=True)
        runtime_classpath.symlink_to(source_classpath)
        (runtime_bundle / "component.d").mkdir()
        environment = os.environ.copy()
        environment.update({
            "TEXTUS_SIE_PREBUILT_WAREHOUSE": str(warehouse),
            "TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE": str(runtime_bundle),
            "TEXTUS_SCRAPER_ROOT": str(scraper_root),
            "TEXTUS_BOK_ROOT": str(bok_root),
            "TEXTUS_SIE_PREBUILT_SIE_CAR_SHA256": "0" * 64,
            "TEXTUS_SIE_PREBUILT_SCRAPER_CAR_SHA256": "0" * 64,
            "TEXTUS_SIE_PREBUILT_BOK_CAR_SHA256": "0" * 64,
            "TEXTUS_SIE_PREBUILT_BOK_SAR_SHA256": "0" * 64,
        })
        # When the copied lifecycle is invoked with syntactically valid --prebuilt inputs.
        completed = subprocess.run(
            ["bash", str(fixture_script), "--prebuilt"],
            cwd=fixture_projectroot,
            env=environment,
            capture_output=True,
            text=True,
            timeout=10,
            check=False,
        )
        # Then canonical preflight rejects the nested source-output classpath before runtime use.
        output = completed.stdout + completed.stderr
        _require(completed.returncode != 0, f"Nested runtime-classpath alias --prebuilt unexpectedly succeeded: {output}")
        _require("Prebuilt runtime classpath must not resolve within a source target output" in output,
                 f"Nested runtime-classpath alias was not rejected during --prebuilt preflight: {output}")
        _require("SIE_PACKAGED_CAR_MCP_OK" not in output,
                 f"Nested runtime-classpath alias preflight emitted a success marker: {output}")


def main() -> int:
    projectroot = Path(__file__).resolve().parents[2]
    lifecycle_path = projectroot / "docker/ks-14/scripts/run-packaged-car-mcp-demo.sh"
    try:
        lifecycle = lifecycle_path.read_text()
        _verify_static_contract(projectroot, lifecycle)
        _verify_missing_input_fails_before_runtime(projectroot, lifecycle_path)
        _verify_nested_runtime_classpath_alias_fails_before_runtime(lifecycle_path)
    except (AssertionError, OSError, subprocess.SubprocessError) as error:
        print(f"SIE_PREBUILT_PACKAGED_CONTRACT_FAILED: {error}", file=sys.stderr)
        return 1

    print("entrypoint=legacy-zero-argument prebuilt_inputs=explicit runtime=prebuilt-packaged-only")
    print("SIE_PREBUILT_PACKAGED_CONTRACT_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
