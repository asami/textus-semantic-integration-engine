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
    require_prebuilt_input TEXTUS_SIE_PREBUILT_SIE_CAR_SHA256
    require_prebuilt_input TEXTUS_SIE_PREBUILT_SCRAPER_CAR_SHA256
    require_prebuilt_input TEXTUS_SIE_PREBUILT_BOK_CAR_SHA256
    require_prebuilt_input TEXTUS_SIE_PREBUILT_BOK_SAR_SHA256
    WAREHOUSE="$TEXTUS_SIE_PREBUILT_WAREHOUSE"
    runtime_bundle="$TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE"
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

required_inputs=("$BOK_ROOT/project.yaml" "$SCRAPER_ROOT/project.yaml" "$BOK_FIXTURE_ROOT/metadata/cncf/knowledge-source.json")
if [[ "$mode" == "legacy" ]]; then
  required_inputs+=("$SAR_DESCRIPTOR")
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

publish_car() {
  local projectroot="$1"
  local name
  local version
  local targetcar
  local warehousecar
  name="$(project_value "$projectroot" 'data.fetch("project").fetch("name")')"
  version="$(project_value "$projectroot" 'data.fetch("project").fetch("component").fetch("version")')"
  targetcar="$projectroot/target/$name-$version.car"
  warehousecar="$WAREHOUSE/repository/car/$name/$version/$name-$version.car"

  (
    cd "$projectroot"
    sbt --batch 'set cozyLocalWarehouseDir := file(sys.env("TEXTUS_SIE_WAREHOUSE"))' cozyPublishLocalCar
  )
  if [[ ! -f "$targetcar" || ! -f "$warehousecar" ]]; then
    echo "Current CAR or local warehouse CAR is missing for $name:$version." >&2
    exit 1
  fi
  if ! cmp -s "$targetcar" "$warehousecar"; then
    echo "Local warehouse CAR does not match the current $name:$version CAR." >&2
    exit 1
  fi
  printf '%s:%s\n' "$name" "$version"
}

copy_warehouse_car() {
  local projectroot="$1"
  local destination="$2"
  local name
  local version
  name="$(project_value "$projectroot" 'data.fetch("project").fetch("name")')"
  version="$(project_value "$projectroot" 'data.fetch("project").fetch("component").fetch("version")')"
  cp "$WAREHOUSE/repository/car/$name/$version/$name-$version.car" "$destination/"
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

validate_prebuilt_runtime() {
  local component
  local version
  local warehouse_car
  local bundle_car
  local artifact_name
  local expected_sha256
  local shared_default_warehouse
  local targetroot
  local runtime_classpath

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
  if [[ -d "$HOME/.cncf/local" ]]; then
    shared_default_warehouse="$(canonicalize_existing_path "$HOME/.cncf/local")"
    if path_is_within "$WAREHOUSE" "$shared_default_warehouse"; then
      echo "TEXTUS_SIE_PREBUILT_WAREHOUSE must identify a task-private warehouse, not the shared default." >&2
      exit 1
    fi
  fi
  prebuilt_source_target_roots=()
  for component in "$PROJECT_ROOT" "$SCRAPER_ROOT" "$BOK_ROOT"; do
    targetroot="$(canonicalize_source_target_root "$component/target")"
    prebuilt_source_target_roots+=("$targetroot")
    if path_is_within "$runtime_bundle" "$targetroot"; then
      echo "TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE must identify a non-project-output prebuilt bundle directory." >&2
      exit 1
    fi
  done
  if [[ ! -f "$runtime_bundle/target/cncf.d/runtime-classpath.txt" || ! -d "$runtime_bundle/component.d" ]]; then
    echo "Prebuilt runtime bundle must contain target/cncf.d/runtime-classpath.txt and component.d/." >&2
    exit 1
  fi
  runtime_classpath="$(canonicalize_existing_path "$runtime_bundle/target/cncf.d/runtime-classpath.txt")"
  reject_prebuilt_source_target_artifact "runtime classpath" "$runtime_classpath"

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
    warehouse_car="$WAREHOUSE/repository/car/$artifact_name/$version/$artifact_name-$version.car"
    bundle_car="$runtime_bundle/component.d/$artifact_name-$version.car"
    validate_sha256 "$artifact_name CAR" "$warehouse_car" "$expected_sha256"
    validate_sha256 "$artifact_name bundled CAR" "$bundle_car" "$expected_sha256"
    if ! cmp -s "$warehouse_car" "$bundle_car"; then
      echo "Prebuilt bundle CAR does not match warehouse CAR: $artifact_name:$version" >&2
      exit 1
    fi
  done

  WAREHOUSE_SAR="$runtime_bundle/$SAR_NAME-$SAR_VERSION.sar"
  validate_sha256 "textus-bok-codex SAR" "$WAREHOUSE_SAR" "$TEXTUS_SIE_PREBUILT_BOK_SAR_SHA256"
}

car_selector="textus-semantic-integration-engine:$(project_value "$PROJECT_ROOT" 'data.fetch("project").fetch("component").fetch("version")')"
WAREHOUSE_SAR="$WAREHOUSE/repository/sar/$SAR_NAME/$SAR_VERSION/$SAR_NAME-$SAR_VERSION.sar"

# --prebuilt must reject incomplete or inconsistent artifacts before it examines
# Docker state or takes ownership of a runtime/container resource.
if [[ "$mode" == "prebuilt" ]]; then
  validate_prebuilt_runtime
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
  for _ in $(seq 1 180); do
    if curl -fsS "$BASE_URL/web" >/dev/null 2>&1; then
      return 0
    fi
    if ! (
      cd "$KS14_DIR"
      docker compose --profile server ps --status running -q cncf | grep -q .
    ); then
      echo "The packaged-CAR CNCF container exited before becoming ready." >&2
      (
        cd "$KS14_DIR"
        docker compose --profile server logs --no-color --tail=120 cncf
      ) >&2
      return 1
    fi
    sleep 1
  done
  echo "Timed out waiting for the packaged-CAR server at $BASE_URL" >&2
  return 1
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

owned_cncf="true"
packaged_stack_started="true"
"$SCRIPT_DIR/start-full-stack.sh"
wait_for_server
"$PROJECT_ROOT/scripts/demo/probe-packaged-car-routes.py" --base-url "$BASE_URL"

provider_state_owned="true"
cleanup_provider_state
"$BOK_ROOT/scripts/probe-bok-codex-sar.py" \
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
if curl -fsS "$BASE_URL/web" >/dev/null 2>&1; then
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
