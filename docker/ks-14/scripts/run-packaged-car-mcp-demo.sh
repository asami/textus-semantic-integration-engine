#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
KS14_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
BOK_ROOT="${TEXTUS_BOK_ROOT:-$(cd "$PROJECT_ROOT/.." && pwd)/textus-bok}"
SCRAPER_ROOT="${TEXTUS_SCRAPER_ROOT:-$(cd "$PROJECT_ROOT/.." && pwd)/textus-scraper}"
CNCF_PORT="${TEXTUS_SIE_CNCF_PORT:-18006}"
BASE_URL="${CNCF_HTTP_BASEURL:-http://127.0.0.1:$CNCF_PORT}"
CHROMA_COLLECTION="${TEXTUS_SIE_CHROMA_COLLECTION:-simplemodeling}"
BOK_SOURCE_ID="urn:textus:bok:packaged-demo"
BOK_DATASET_ID="urn:textus:bok:packaged-demo"
SAR_DESCRIPTOR="$BOK_ROOT/examples/bok-codex-sar/subsystem-descriptor.yaml"
BOK_FIXTURE_ROOT="$BOK_ROOT/examples/bok-codex-sar/fixtures"
SAR_NAME="textus-bok-codex"
SAR_VERSION="0.1.0-SNAPSHOT"
SAR_SELECTOR="$SAR_NAME:$SAR_VERSION"
WAREHOUSE_SAR=""
runtime_bundle=""
prebuilt_launcher_closure=""
prebuilt_component_dependency_cache=""
runtime_bundle_owned="false"
mode="legacy"
owned_cncf="false"
provider_state_owned="false"
packaged_stack_started="false"
prebuilt_source_target_roots=()

usage() {
  echo "Usage: $(basename "$0") [--prebuilt]" >&2
}

require_prebuilt_input() {
  local name="$1"
  if [[ -z "${!name:-}" ]]; then
    echo "$name must be explicitly set for --prebuilt mode." >&2
    exit 1
  fi
}

case "$#" in
  0)
    WAREHOUSE="${TEXTUS_SIE_WAREHOUSE:-$HOME/.cncf/local}"
    ;;
  1)
    if [[ "$1" != "--prebuilt" ]]; then
      usage
      exit 1
    fi
    mode="prebuilt"
    require_prebuilt_input TEXTUS_SIE_PREBUILT_WAREHOUSE
    require_prebuilt_input TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE
    require_prebuilt_input TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE
    require_prebuilt_input TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE_SHA256
    require_prebuilt_input TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE
    require_prebuilt_input TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE_SHA256
    require_prebuilt_input TEXTUS_SIE_PREBUILT_SIE_CAR_SHA256
    require_prebuilt_input TEXTUS_SIE_PREBUILT_SCRAPER_CAR_SHA256
    require_prebuilt_input TEXTUS_SIE_PREBUILT_BOK_CAR_SHA256
    require_prebuilt_input TEXTUS_SIE_PREBUILT_BOK_SAR_SHA256
    require_prebuilt_input TEXTUS_SIE_PREBUILT_BOK_FIXTURE_MANIFEST_SHA256
    WAREHOUSE="$TEXTUS_SIE_PREBUILT_WAREHOUSE"
    runtime_bundle="$TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"
    prebuilt_launcher_closure="$TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE"
    prebuilt_component_dependency_cache="$TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE"
    ;;
  *)
    usage
    exit 1
    ;;
esac

if ! command -v ruby >/dev/null 2>&1; then
  echo "Ruby is required to read project.yaml." >&2
  exit 1
fi

required_inputs=("$BOK_ROOT/project.yaml" "$SCRAPER_ROOT/project.yaml")
if [[ "$mode" == "legacy" ]]; then
  required_inputs+=("$BOK_FIXTURE_ROOT/metadata/cncf/knowledge-source.json" "$SAR_DESCRIPTOR")
fi
for required in "${required_inputs[@]}"; do
  if [[ ! -f "$required" ]]; then
    echo "Required packaged SAR input is missing: $required" >&2
    exit 1
  fi
done

project_value() {
  local projectroot="$1"
  local expression="$2"
  ruby -ryaml -e "data = YAML.safe_load(File.read(ARGV[0]), aliases: false); puts $expression" \
    "$projectroot/project.yaml"
}

car_warehouse_path() {
  local projectroot="$1"
  ruby -ryaml -e '
    data = YAML.safe_load(File.read(ARGV.fetch(0)), aliases: false)
    warehouse = ARGV.fetch(1)
    warehouse = File.realpath(warehouse) if ARGV.fetch(2) == "prebuilt"
    warehouse_car_root = File.join(warehouse, "repository", "car")
    project = data.fetch("project")
    namespace = project.fetch("namespace")
    module_name = data.fetch("warehouse").fetch("repository_artifacts").fetch("modules").fetch(0)
    version = project.fetch("component").fetch("version")
    metadata_components = namespace.split(".") + [module_name, version]
    abort "Invalid prebuilt warehouse CAR metadata component." unless metadata_components.all? { |component| component.is_a?(String) && !component.empty? && component != "." && component != ".." && !component.include?("/") && !component.include?("\\") }
    candidate = File.join(warehouse_car_root, *namespace.split("."), module_name, version, "#{module_name}-#{version}.car")
    if ARGV.fetch(2) == "prebuilt"
      candidate = File.realpath(candidate)
      abort "Prebuilt warehouse CAR escapes task-private warehouse CAR hierarchy: #{candidate}" unless candidate.start_with?(warehouse_car_root + "/")
    end
    puts candidate
  ' "$projectroot/project.yaml" "$WAREHOUSE" "$mode"
}

publish_car() {
  local projectroot="$1"
  local module_name
  local version
  local targetcar
  local warehousecar
  module_name="$(project_value "$projectroot" 'data.fetch("warehouse").fetch("repository_artifacts").fetch("modules").fetch(0)')"
  version="$(project_value "$projectroot" 'data.fetch("project").fetch("component").fetch("version")')"
  targetcar="$projectroot/target/$module_name-$version.car"
  warehousecar="$(car_warehouse_path "$projectroot")"

  (
    cd "$projectroot"
    sbt --batch 'set cozyLocalWarehouseDir := file(sys.env("TEXTUS_SIE_WAREHOUSE"))' cozyPublishLocalCar
  )
  if [[ ! -f "$targetcar" || ! -f "$warehousecar" ]]; then
    echo "Current CAR or local warehouse CAR is missing for $module_name:$version." >&2
    exit 1
  fi
  if ! cmp -s "$targetcar" "$warehousecar"; then
    echo "Local warehouse CAR does not match the current $module_name:$version CAR." >&2
    exit 1
  fi
  printf '%s:%s\n' "$module_name" "$version"
}

copy_warehouse_car() {
  local projectroot="$1"
  local destination="$2"
  cp "$(car_warehouse_path "$projectroot")" "$destination/"
}

validate_sha256() {
  local label="$1"
  local artifact="$2"
  local expected="$3"
  local actual
  if [[ ! "$expected" =~ ^[[:xdigit:]]{64}$ ]]; then
    echo "Expected SHA-256 for $label must be 64 hexadecimal characters." >&2
    exit 1
  fi
  if [[ ! -f "$artifact" ]]; then
    echo "Required prebuilt $label is missing: $artifact" >&2
    exit 1
  fi
  reject_prebuilt_source_target_artifact "$label" "$(canonicalize_existing_path "$artifact")"
  actual="$(shasum -a 256 "$artifact" | awk '{print $1}')"
  if [[ "$(normalize_sha256 "$actual")" != "$(normalize_sha256 "$expected")" ]]; then
    echo "Prebuilt $label SHA-256 does not match: $artifact" >&2
    exit 1
  fi
}

normalize_sha256() {
  LC_ALL=C tr '[:upper:]' '[:lower:]' <<<"$1"
}

canonicalize_existing_path() {
  ruby -e 'puts File.realpath(ARGV.fetch(0))' "$1"
}

canonicalize_source_target_root() {
  local targetroot="$1"
  local parentroot

  if [[ -e "$targetroot" ]]; then
    canonicalize_existing_path "$targetroot"
    return
  fi
  parentroot="$(canonicalize_existing_path "$(dirname "$targetroot")")"
  printf '%s/%s\n' "$parentroot" "$(basename "$targetroot")"
}

path_is_within() {
  local candidate="$1"
  local root="$2"

  [[ "$candidate" == "$root" || "$candidate" == "$root/"* ]]
}

paths_overlap() {
  local first="$1"
  local second="$2"

  path_is_within "$first" "$second" || path_is_within "$second" "$first"
}

reject_prebuilt_source_target_artifact() {
  local label="$1"
  local artifact="$2"
  local targetroot

  for targetroot in "${prebuilt_source_target_roots[@]}"; do
    if path_is_within "$artifact" "$targetroot"; then
      echo "Prebuilt $label must not resolve within a source target output: $artifact" >&2
      exit 1
    fi
  done
}

require_runtime_bundle_containment() {
  local label="$1"
  local candidate="$2"

  if ! path_is_within "$candidate" "$runtime_bundle"; then
    echo "Prebuilt $label escapes runtime bundle: $candidate" >&2
    exit 1
  fi
}

validate_prebuilt_runtime() {
  local component
  local version
  local warehouse_car
  local bundle_car
  local artifact_name
  local expected_sha256
  local targetroot
  local runtime_classpath
  local component_directory

  if [[ ! -d "$WAREHOUSE" ]]; then
    echo "TEXTUS_SIE_PREBUILT_WAREHOUSE must identify a task-private warehouse, not the shared default." >&2
    exit 1
  fi
  if [[ ! -d "$runtime_bundle" ]]; then
    echo "TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE must identify a non-project-output prebuilt bundle directory." >&2
    exit 1
  fi
  WAREHOUSE="$(canonicalize_existing_path "$WAREHOUSE")"
  runtime_bundle="$(canonicalize_existing_path "$runtime_bundle")"
  prebuilt_source_target_roots=()
  for component in "$PROJECT_ROOT" "$SCRAPER_ROOT" "$BOK_ROOT"; do
    targetroot="$(canonicalize_source_target_root "$component/target")"
    prebuilt_source_target_roots+=("$targetroot")
    if paths_overlap "$runtime_bundle" "$targetroot"; then
      echo "TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE must identify a non-project-output prebuilt bundle directory." >&2
      exit 1
    fi
  done
  runtime_bundle="$(validate_prebuilt_input_root TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE "$runtime_bundle")"
  WAREHOUSE="$(validate_prebuilt_input_root TEXTUS_SIE_PREBUILT_WAREHOUSE "$WAREHOUSE")"
  if [[ ! -f "$runtime_bundle/target/cncf.d/runtime-classpath.txt" || ! -d "$runtime_bundle/component.d" ]]; then
    echo "Prebuilt runtime bundle must contain target/cncf.d/runtime-classpath.txt and component.d/." >&2
    exit 1
  fi
  runtime_classpath="$(canonicalize_existing_path "$runtime_bundle/target/cncf.d/runtime-classpath.txt")"
  require_runtime_bundle_containment "runtime classpath" "$runtime_classpath"
  reject_prebuilt_source_target_artifact "runtime classpath" "$runtime_classpath"
  validate_prebuilt_runtime_classpath_entries "$runtime_classpath"
  validate_prebuilt_runtime_fixture
  component_directory="$(canonicalize_existing_path "$runtime_bundle/component.d")"
  require_runtime_bundle_containment "component directory" "$component_directory"

  for component in "$PROJECT_ROOT" "$SCRAPER_ROOT" "$BOK_ROOT"; do
    version="$(project_value "$component" 'data.fetch("project").fetch("component").fetch("version")')"
    case "$component" in
      "$PROJECT_ROOT")
        artifact_name="textus-semantic-integration-engine"
        expected_sha256="$TEXTUS_SIE_PREBUILT_SIE_CAR_SHA256"
        ;;
      "$SCRAPER_ROOT")
        artifact_name="textus-scraper"
        expected_sha256="$TEXTUS_SIE_PREBUILT_SCRAPER_CAR_SHA256"
        ;;
      "$BOK_ROOT")
        artifact_name="textus-bok"
        expected_sha256="$TEXTUS_SIE_PREBUILT_BOK_CAR_SHA256"
        ;;
    esac
    warehouse_car="$(car_warehouse_path "$component")"
    bundle_car="$(canonicalize_existing_path "$component_directory/$artifact_name-$version.car")"
    require_runtime_bundle_containment "$artifact_name bundled CAR" "$bundle_car"
    validate_sha256 "$artifact_name CAR" "$warehouse_car" "$expected_sha256"
    validate_sha256 "$artifact_name bundled CAR" "$bundle_car" "$expected_sha256"
    if ! cmp -s "$warehouse_car" "$bundle_car"; then
      echo "Prebuilt bundle CAR does not match warehouse CAR: $artifact_name:$version" >&2
      exit 1
    fi
  done

  WAREHOUSE_SAR="$(canonicalize_existing_path "$runtime_bundle/$SAR_NAME-$SAR_VERSION.sar")"
  require_runtime_bundle_containment "textus-bok-codex SAR" "$WAREHOUSE_SAR"
  validate_sha256 "textus-bok-codex SAR" "$WAREHOUSE_SAR" "$TEXTUS_SIE_PREBUILT_BOK_SAR_SHA256"
}

validate_prebuilt_runtime_classpath_entries() {
  local classpath="$1"

  ruby -e '
    root = File.realpath(ARGV.fetch(0))
    classpath_path = File.realpath(ARGV.fetch(1))
    lines = File.readlines(classpath_path, chomp: true)
    abort "Prebuilt runtime classpath must contain exactly one nonempty line." unless lines.length == 1 && !lines.fetch(0).empty?
    entries = lines.fetch(0).split(":", -1)
    abort "Prebuilt runtime classpath has an empty entry." if entries.any?(&:empty?)
    entries.each do |entry|
      match = %r{\A/workspace/runtime-dev/lib/([^/]+\.jar)\z}.match(entry)
      abort "Invalid prebuilt runtime classpath entry: #{entry}" unless match
      host_path = File.join(root, "lib", match[1])
      begin
        stat = File.lstat(host_path)
      rescue Errno::ENOENT
        abort "Prebuilt runtime classpath entry is missing from runtime bundle: #{entry}"
      end
      abort "Prebuilt runtime classpath entry is a symbolic link: #{entry}" if stat.symlink?
      abort "Prebuilt runtime classpath entry is not a regular JAR: #{entry}" unless stat.file?
      resolved_path = File.realpath(host_path)
      abort "Prebuilt runtime classpath entry escapes runtime bundle: #{entry}" unless resolved_path.start_with?(File.join(root, "lib") + "/")
    end
  ' "$runtime_bundle" "$classpath"
}

validate_prebuilt_runtime_fixture() {
  local manifest="$runtime_bundle/bok-fixture-manifest.json"

  validate_prebuilt_input_sha256 \
    "BoK fixture manifest" "$manifest" "$TEXTUS_SIE_PREBUILT_BOK_FIXTURE_MANIFEST_SHA256"
  BOK_FIXTURE_ROOT="$(ruby -rjson -rdigest -rfind -e '
    root = File.realpath(ARGV.fetch(0))
    manifest_path = File.realpath(ARGV.fetch(1))
    expected_manifest = File.join(root, "bok-fixture-manifest.json")
    abort "Invalid prebuilt BoK fixture manifest path." unless manifest_path == expected_manifest
    fixture_path = File.join(root, "bok-fixture")
    fixture_stat = File.lstat(fixture_path)
    abort "Prebuilt BoK fixture root is a symbolic link." if fixture_stat.symlink?
    abort "Prebuilt BoK fixture root is not a directory." unless fixture_stat.directory?
    fixture_root = File.realpath(fixture_path)
    abort "Prebuilt BoK fixture root escapes runtime bundle." unless fixture_root.start_with?(root + "/")
    manifest = JSON.parse(File.read(manifest_path))
    abort "Invalid prebuilt BoK fixture manifest shape." unless manifest.keys.sort == %w[entries schemaVersion]
    abort "Invalid prebuilt BoK fixture manifest schema." unless manifest.fetch("schemaVersion") == 1
    entries = manifest.fetch("entries")
    abort "Invalid prebuilt BoK fixture manifest entries." unless entries.is_a?(Array) && !entries.empty?
    entry_paths = []
    entries.each do |entry|
      abort "Invalid prebuilt BoK fixture entry shape." unless entry.is_a?(Hash) && entry.keys.sort == %w[path sha256]
      relative_path = entry.fetch("path")
      abort "Invalid prebuilt BoK fixture entry path." unless relative_path.is_a?(String) && !relative_path.empty? && relative_path.split("/").none? { |part| part.empty? || part == "." || part == ".." }
      digest = entry.fetch("sha256")
      abort "Invalid prebuilt BoK fixture entry digest." unless digest.is_a?(String) && digest.match?(/\A[0-9a-fA-F]{64}\z/)
      path = File.join(fixture_root, relative_path)
      begin
        stat = File.lstat(path)
      rescue Errno::ENOENT
        abort "Listed prebuilt BoK fixture entry is missing."
      end
      abort "Prebuilt BoK fixture entry is a symbolic link." if stat.symlink?
      abort "Prebuilt BoK fixture entry is not a regular file." unless stat.file?
      path = File.realpath(path)
      abort "Prebuilt BoK fixture entry escapes its root." unless path.start_with?(fixture_root + "/")
      abort "Prebuilt BoK fixture entry digest does not match." unless Digest::SHA256.file(path).hexdigest.casecmp?(digest)
      entry_paths << relative_path
    end
    abort "Prebuilt BoK fixture entries are not ordered and unique." unless entry_paths == entry_paths.sort && entry_paths.uniq == entry_paths
    abort "Required prebuilt BoK fixture knowledge source is missing." unless entry_paths.include?("metadata/cncf/knowledge-source.json")
    actual_paths = []
    Find.find(fixture_root) do |path|
      next if path == fixture_root
      stat = File.lstat(path)
      abort "Prebuilt BoK fixture contains a symbolic link." if stat.symlink?
      if stat.file?
        relative_path = path.delete_prefix(fixture_root + "/")
        abort "Unlisted prebuilt BoK fixture file." unless entry_paths.include?(relative_path)
        actual_paths << relative_path
      elsif !stat.directory?
        abort "Prebuilt BoK fixture contains a special file."
      end
    end
    abort "Prebuilt BoK fixture entry list does not exactly seal fixture contents." unless actual_paths.sort == entry_paths
    puts fixture_root
  ' "$runtime_bundle" "$manifest")"
}

validate_prebuilt_input_root() {
  local label="$1"
  local candidate="$2"
  local sharedroot
  local sourceroot
  local targetroot
  local component

  if [[ ! -d "$candidate" ]]; then
    echo "$label must identify an existing task-private directory." >&2
    exit 1
  fi
  candidate="$(canonicalize_existing_path "$candidate")"
  for sharedroot in "$HOME/.cncf/local" "$HOME/.cache/coursier" "$HOME/Library/Caches/Coursier/v1"; do
    if [[ -e "$sharedroot" ]]; then
      sharedroot="$(canonicalize_existing_path "$sharedroot")"
      if paths_overlap "$candidate" "$sharedroot"; then
        echo "$label must be distinct from a default shared warehouse or cache root." >&2
        exit 1
      fi
    fi
  done
  for targetroot in "${prebuilt_source_target_roots[@]}"; do
    if path_is_within "$candidate" "$targetroot"; then
      echo "$label must not overlap a source target output: $candidate" >&2
      exit 1
    fi
  done
  for component in "$PROJECT_ROOT" "$SCRAPER_ROOT" "$BOK_ROOT"; do
    sourceroot="$(canonicalize_existing_path "$component")"
    if paths_overlap "$candidate" "$sourceroot"; then
      echo "$label must not overlap a source checkout: $candidate" >&2
      exit 1
    fi
  done
  printf '%s\n' "$candidate"
}

validate_prebuilt_input_sha256() {
  local label="$1"
  local artifact="$2"
  local expected="$3"
  local actual

  if [[ ! "$expected" =~ ^[[:xdigit:]]{64}$ ]]; then
    echo "Expected SHA-256 for $label must be 64 hexadecimal characters." >&2
    exit 1
  fi
  if [[ ! -f "$artifact" ]]; then
    echo "Required prebuilt $label is missing: $artifact" >&2
    exit 1
  fi
  actual="$(shasum -a 256 "$artifact" | awk '{print $1}')"
  if [[ "$(normalize_sha256 "$actual")" != "$(normalize_sha256 "$expected")" ]]; then
    echo "Prebuilt $label SHA-256 does not match: $artifact" >&2
    exit 1
  fi
}

validate_prebuilt_launcher_closure() {
  local manifest

  prebuilt_launcher_closure="$(validate_prebuilt_input_root \
    TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE "$prebuilt_launcher_closure")"
  manifest="$prebuilt_launcher_closure/sealed-launcher.json"
  validate_prebuilt_input_sha256 \
    "sealed launcher manifest" "$manifest" "$TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE_SHA256"
  ruby -rjson -rdigest -e '
    root = File.realpath(ARGV.fetch(0))
    manifest_path = File.realpath(ARGV.fetch(1))
    abort "Invalid sealed launcher manifest path." unless manifest_path == File.join(root, "sealed-launcher.json")
    manifest = JSON.parse(File.read(manifest_path))
    abort "Invalid sealed launcher manifest shape." unless manifest.keys.sort == %w[executable schemaVersion sha256]
    abort "Invalid sealed launcher schema." unless manifest.fetch("schemaVersion") == 1
    executable = manifest.fetch("executable")
    abort "Invalid sealed launcher executable path." unless executable == "bin/cncf"
    abort "Invalid sealed launcher digest." unless manifest.fetch("sha256").match?(/\A[0-9a-fA-F]{64}\z/)
    executable_path = File.realpath(File.join(root, executable))
    abort "Sealed launcher executable escapes its root." unless executable_path.start_with?(root + "/")
    abort "Sealed launcher executable is not runnable." unless File.file?(executable_path) && File.executable?(executable_path)
    abort "Sealed launcher executable digest does not match." unless Digest::SHA256.file(executable_path).hexdigest.casecmp?(manifest.fetch("sha256"))
  ' "$prebuilt_launcher_closure" "$manifest"
}

validate_prebuilt_component_dependency_cache() {
  local manifest

  prebuilt_component_dependency_cache="$(validate_prebuilt_input_root \
    TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE "$prebuilt_component_dependency_cache")"
  manifest="$prebuilt_component_dependency_cache/component-dependency-cache.json"
  validate_prebuilt_input_sha256 \
    "component dependency cache manifest" "$manifest" "$TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE_SHA256"
  ruby -rjson -rdigest -rfind -e '
    root = File.realpath(ARGV.fetch(0))
    manifest_path = File.realpath(ARGV.fetch(1))
    abort "Invalid component dependency cache manifest path." unless manifest_path == File.join(root, "component-dependency-cache.json")
    manifest = JSON.parse(File.read(manifest_path))
    abort "Invalid component dependency cache manifest shape." unless manifest.keys.sort == %w[coordinates entries schemaVersion]
    abort "Invalid component dependency cache schema." unless manifest.fetch("schemaVersion") == 1
    abort "Invalid component dependency coordinates." unless manifest.fetch("coordinates") == ["org.jsoup:jsoup:1.18.1"]
    entries = manifest.fetch("entries")
    abort "Invalid component dependency cache entries." unless entries.is_a?(Array) && !entries.empty?
    entry_paths = []
    entries.each do |entry|
      abort "Invalid component dependency cache entry shape." unless entry.is_a?(Hash) && entry.keys.sort == %w[path sha256]
      relative_path = entry.fetch("path")
      abort "Invalid component dependency cache entry path." unless relative_path.is_a?(String) && relative_path.start_with?("cache/") && !relative_path.empty? && relative_path.split("/").none? { |part| part.empty? || part == "." || part == ".." }
      digest = entry.fetch("sha256")
      abort "Invalid component dependency cache entry digest." unless digest.is_a?(String) && digest.match?(/\A[0-9a-fA-F]{64}\z/)
      path = File.join(root, relative_path)
      begin
        stat = File.lstat(path)
      rescue Errno::ENOENT
        abort "Listed component dependency cache entry is missing."
      end
      abort "Component dependency cache entry is a symbolic link." if stat.symlink?
      abort "Component dependency cache entry is not a regular file." unless stat.file?
      path = File.realpath(path)
      abort "Component dependency cache entry escapes its root." unless path.start_with?(root + "/")
      abort "Component dependency cache entry digest does not match." unless Digest::SHA256.file(path).hexdigest.casecmp?(digest)
      entry_paths << relative_path
    end
    abort "Component dependency cache entries are not ordered and unique." unless entry_paths == entry_paths.sort && entry_paths.uniq == entry_paths
    abort "Resolved jsoup JAR is missing from component dependency cache entries." unless entry_paths.any? { |relative_path| relative_path.end_with?("/org/jsoup/jsoup/1.18.1/jsoup-1.18.1.jar") }
    cache_root = File.join(root, "cache")
    begin
      cache_stat = File.lstat(cache_root)
    rescue Errno::ENOENT
      abort "Component dependency cache directory is missing."
    end
    abort "Component dependency cache directory is a symbolic link." if cache_stat.symlink?
    abort "Component dependency cache directory is not a directory." unless cache_stat.directory?
    cache_root = File.realpath(cache_root)
    abort "Component dependency cache directory escapes its root." unless cache_root.start_with?(root + "/")
    actual_paths = []
    Find.find(cache_root) do |path|
      next if path == cache_root
      stat = File.lstat(path)
      abort "Component dependency cache contains a symbolic link." if stat.symlink?
      if stat.file?
        relative_path = path.delete_prefix(root + "/")
        abort "Unlisted component dependency cache file." unless entry_paths.include?(relative_path)
        actual_paths << relative_path
      elsif !stat.directory?
        abort "Component dependency cache contains a special file."
      end
    end
    abort "Component dependency cache entry list does not exactly seal cache contents." unless actual_paths.sort == entry_paths
  ' "$prebuilt_component_dependency_cache" "$manifest"
}

car_selector="textus-semantic-integration-engine:$(project_value "$PROJECT_ROOT" 'data.fetch("project").fetch("component").fetch("version")')"
WAREHOUSE_SAR="$WAREHOUSE/repository/sar/$SAR_NAME/$SAR_VERSION/$SAR_NAME-$SAR_VERSION.sar"

# --prebuilt must reject incomplete or inconsistent artifacts before it examines
# Docker state or takes ownership of a runtime/container resource.
if [[ "$mode" == "prebuilt" ]]; then
  validate_prebuilt_runtime
  validate_prebuilt_launcher_closure
  validate_prebuilt_component_dependency_cache
fi

cleanup_provider_state() {
  "$PROJECT_ROOT/scripts/demo/cleanup-provider-datasets.py" \
    --collection "$CHROMA_COLLECTION" \
    --vector-dataset-id "$BOK_DATASET_ID" \
    --rdf-dataset-id "$BOK_DATASET_ID"
}

restore_reusable_stores() {
  (
    cd "$KS14_DIR"
    docker compose --profile server rm -sf fuseki init-fuseki sie-embedding >/dev/null 2>&1
  )
  env -u COMPOSE_FILE "$SCRIPT_DIR/start-stores.sh"
  for _ in {1..60}; do
    if "$SCRIPT_DIR/check-stores.sh" >/dev/null 2>&1; then
      "$SCRIPT_DIR/check-stores.sh"
      return 0
    fi
    sleep 1
  done
  "$SCRIPT_DIR/check-stores.sh"
}

prepare_prebuilt_sidecars() {
  (
    cd "$KS14_DIR"
    docker compose --profile server rm -sf fuseki init-fuseki sie-embedding >/dev/null
  )
}

cleanup() {
  local status=$?
  trap - EXIT INT TERM
  (
    set +e
    if [[ "$provider_state_owned" == "true" ]]; then
      cleanup_provider_state >/dev/null 2>&1
    fi
    if [[ "$owned_cncf" == "true" ]]; then
      cd "$KS14_DIR"
      docker compose --profile server rm -sf cncf >/dev/null 2>&1
    fi
    if [[ "$packaged_stack_started" == "true" ]]; then
      restore_reusable_stores >/dev/null 2>&1
    fi
    if [[ "$runtime_bundle_owned" == "true" && -n "$runtime_bundle" ]]; then
      rm -rf "$runtime_bundle"
    fi
  )
  exit "$status"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

wait_for_server() {
  for _ in $(seq 1 360); do
    if curl -fsS "$BASE_URL/openapi.json" >/dev/null 2>&1; then
      return 0
    fi
    if ! (
      cd "$KS14_DIR"
      docker compose --profile server ps --status running -q cncf | grep -q .
    ); then
      echo "The packaged-CAR CNCF container exited before becoming ready." >&2
      show_cncf_logs >&2
      return 1
    fi
    sleep 1
  done
  echo "Timed out waiting for the packaged-CAR server at $BASE_URL" >&2
  show_cncf_logs >&2
  return 1
}

show_cncf_logs() {
  (
    cd "$KS14_DIR"
    docker compose --profile server logs --no-color --tail=120 cncf
  ) || true
}

if (
  cd "$KS14_DIR"
  docker compose --profile server ps -aq cncf | grep -q .
); then
  echo "A KS-14 CNCF container already exists; refusing to reuse or replace unowned state." >&2
  exit 1
fi
if lsof -nP -iTCP:"$CNCF_PORT" -sTCP:LISTEN >/dev/null 2>&1; then
  echo "TCP port $CNCF_PORT is already in use; refusing to reuse an unowned server." >&2
  exit 1
fi

export TEXTUS_SIE_WAREHOUSE="$WAREHOUSE"
export TEXTUS_SIE_CNCF_PORT="$CNCF_PORT"
export TEXTUS_BOK_FIXTURE_ROOT="$BOK_FIXTURE_ROOT"
export COMPOSE_FILE="$KS14_DIR/docker-compose.yml:$KS14_DIR/docker-compose.packaged.yml"
if [[ "$mode" == "prebuilt" ]]; then
  export COMPOSE_FILE="$COMPOSE_FILE:$KS14_DIR/docker-compose.prebuilt-launcher.yml"
fi

if [[ "$mode" == "legacy" ]]; then
  publish_car "$PROJECT_ROOT"
  publish_car "$SCRAPER_ROOT"
  publish_car "$BOK_ROOT"
  "$PROJECT_ROOT/scripts/update-runtime-classpath.sh"

  runtime_bundle="$(mktemp -d "$PROJECT_ROOT/target/ks14-runtime-dev.XXXXXX")"
  runtime_bundle_owned="true"
  "$PROJECT_ROOT/scripts/demo/prepare-runtime-dev-bundle.py" \
    --runtime-classpath "$PROJECT_ROOT/target/cncf.d/runtime-classpath.txt" \
    --output "$runtime_bundle" \
    --container-root "/workspace/runtime-dev"
  mkdir -p "$runtime_bundle/component.d"
  copy_warehouse_car "$PROJECT_ROOT" "$runtime_bundle/component.d"
  copy_warehouse_car "$SCRAPER_ROOT" "$runtime_bundle/component.d"
  copy_warehouse_car "$BOK_ROOT" "$runtime_bundle/component.d"
  mkdir -p "$(dirname "$WAREHOUSE_SAR")"
  cp "$SAR_DESCRIPTOR" "$runtime_bundle/subsystem-descriptor.yaml"
  (
    cd "$runtime_bundle"
    zip -q "$WAREHOUSE_SAR" subsystem-descriptor.yaml
    rm subsystem-descriptor.yaml
  )
  if [[ ! -f "$WAREHOUSE_SAR" ]]; then
    echo "Packaged BoK SAR is missing from the local warehouse: $WAREHOUSE_SAR" >&2
    exit 1
  fi
  cp "$WAREHOUSE_SAR" "$runtime_bundle/"
fi
export TEXTUS_SIE_RUNTIME_DEV_BUNDLE="$runtime_bundle"
export TEXTUS_RUNTIME_DEV_DIR="/workspace/runtime-dev"
export TEXTUS_SIE_SAR_ARCHIVE="/workspace/runtime-dev/$SAR_NAME-$SAR_VERSION.sar"
if [[ "$mode" == "prebuilt" ]]; then
  export TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE="$prebuilt_launcher_closure"
  export TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE="$prebuilt_component_dependency_cache"
fi

if [[ "$mode" == "prebuilt" ]]; then
  packaged_stack_started="true"
  prepare_prebuilt_sidecars
fi
owned_cncf="true"
packaged_stack_started="true"
if "$SCRIPT_DIR/start-full-stack.sh"; then
  :
else
  start_full_stack_status=$?
  show_cncf_logs >&2
  exit "$start_full_stack_status"
fi
wait_for_server
"$PROJECT_ROOT/scripts/demo/probe-packaged-car-routes.py" --base-url "$BASE_URL"

provider_state_owned="true"
cleanup_provider_state
"$BOK_ROOT/scripts/test/lib/probe-bok-codex-sar.py" \
  --base-url "$BASE_URL" \
  --source-uri "file:///workspace/bok-fixture/" \
  --expected-rdf-provider fuseki \
  --expected-vector-provider chroma \
  --probe-query "architecture:component" \
  --probe-category architecture \
  --source-id "$BOK_SOURCE_ID" \
  --dataset-id "$BOK_DATASET_ID" \
  --generation "packaged-car-sar-v1"
cleanup_provider_state
provider_state_owned="false"

(
  cd "$KS14_DIR"
  docker compose --profile server rm -sf cncf >/dev/null
)
owned_cncf="false"
restore_reusable_stores
packaged_stack_started="false"
if [[ "$runtime_bundle_owned" == "true" ]]; then
  rm -rf "$runtime_bundle"
  runtime_bundle=""
fi
if curl -fsS "$BASE_URL/openapi.json" >/dev/null 2>&1; then
  echo "The packaged-CAR server still responds after owned-container cleanup." >&2
  exit 1
fi

trap - EXIT INT TERM
if [[ "$mode" == "prebuilt" ]]; then
  echo "car=$car_selector sar=$SAR_SELECTOR warehouse=$WAREHOUSE runtime=prebuilt-packaged-only mcp_probe=shared cleanup=complete"
  echo "SIE_PREBUILT_PACKAGED_ONLY_OK"
else
  echo "car=$car_selector sar=$SAR_SELECTOR warehouse=$WAREHOUSE runtime=project-classpath mcp_probe=shared cleanup=complete"
fi
echo "SIE_PACKAGED_CAR_MCP_OK"
