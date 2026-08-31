#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
KS14_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
BOK_ROOT="${TEXTUS_BOK_ROOT:-$(cd "$PROJECT_ROOT/.." && pwd)/textus-bok}"
SCRAPER_ROOT="${TEXTUS_SCRAPER_ROOT:-$(cd "$PROJECT_ROOT/.." && pwd)/textus-scraper}"
WAREHOUSE="${TEXTUS_SIE_WAREHOUSE:-$HOME/.cncf/local}"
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
WAREHOUSE_SAR="$WAREHOUSE/repository/sar/$SAR_NAME/$SAR_VERSION/$SAR_NAME-$SAR_VERSION.sar"
runtime_bundle=""
owned_cncf="false"
provider_state_owned="false"
packaged_stack_started="false"

if ! command -v ruby >/dev/null 2>&1; then
  echo "Ruby is required to read project.yaml." >&2
  exit 1
fi

for required in "$BOK_ROOT/project.yaml" "$SCRAPER_ROOT/project.yaml" "$SAR_DESCRIPTOR" "$BOK_FIXTURE_ROOT/metadata/cncf/knowledge-source.json"; do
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

car_selector="$(project_value "$PROJECT_ROOT" 'data.fetch("project").fetch("name") + ":" + data.fetch("project").fetch("component").fetch("version")')"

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
    if [[ -n "$runtime_bundle" ]]; then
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

publish_car "$PROJECT_ROOT"
publish_car "$SCRAPER_ROOT"
publish_car "$BOK_ROOT"
"$PROJECT_ROOT/scripts/update-runtime-classpath.sh"

runtime_bundle="$(mktemp -d "$PROJECT_ROOT/target/ks14-runtime-dev.XXXXXX")"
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
rm -rf "$runtime_bundle"
runtime_bundle=""
if curl -fsS "$BASE_URL/web" >/dev/null 2>&1; then
  echo "The packaged-CAR server still responds after owned-container cleanup." >&2
  exit 1
fi

trap - EXIT INT TERM
echo "car=$car_selector sar=$SAR_SELECTOR warehouse=$WAREHOUSE runtime=project-classpath mcp_probe=shared cleanup=complete"
echo "SIE_PACKAGED_CAR_MCP_OK"
