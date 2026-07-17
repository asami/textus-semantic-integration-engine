#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
KS14_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
WAREHOUSE="${TEXTUS_SIE_WAREHOUSE:-$HOME/.cncf/local}"
CNCF_PORT="${TEXTUS_SIE_CNCF_PORT:-19536}"
BASE_URL="${CNCF_HTTP_BASEURL:-http://127.0.0.1:$CNCF_PORT}"
CHROMA_COLLECTION="${TEXTUS_SIE_CHROMA_COLLECTION:-simplemodeling}"
COMPONENT_DATASET_ID="urn:textus:sie:bok-components:bok-site-knowledgehub"
TERM_DATASET_ID="urn:textus:sie:bok-terms:bok-site-knowledgehub"
runtime_bundle=""
owned_cncf="false"
provider_state_owned="false"

if ! command -v ruby >/dev/null 2>&1; then
  echo "Ruby is required to read project.yaml." >&2
  exit 1
fi

car_name="$(ruby -ryaml -e 'data = YAML.safe_load(File.read(ARGV[0]), aliases: false); puts data.fetch("project").fetch("name")' "$PROJECT_ROOT/project.yaml")"
car_version="$(ruby -ryaml -e 'data = YAML.safe_load(File.read(ARGV[0]), aliases: false); puts data.fetch("project").fetch("component").fetch("version")' "$PROJECT_ROOT/project.yaml")"
car_selector="$car_name:$car_version"
target_car="$PROJECT_ROOT/target/$car_name-$car_version.car"
warehouse_car="$WAREHOUSE/repository/car/$car_name/$car_version/$car_name-$car_version.car"

cleanup_provider_state() {
  "$PROJECT_ROOT/scripts/demo/cleanup-provider-datasets.py" \
    --collection "$CHROMA_COLLECTION" \
    --vector-dataset-id "$COMPONENT_DATASET_ID" \
    --vector-dataset-id "$TERM_DATASET_ID" \
    --rdf-dataset-id "$COMPONENT_DATASET_ID" \
    --rdf-dataset-id "$TERM_DATASET_ID"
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
export TEXTUS_SIE_CAR_SELECTOR="$car_selector"
export COMPOSE_FILE="$KS14_DIR/docker-compose.yml:$KS14_DIR/docker-compose.packaged.yml"

cd "$PROJECT_ROOT"
sbt --batch 'set cozyLocalWarehouseDir := file(sys.env("TEXTUS_SIE_WAREHOUSE"))' cozyPublishLocalCar
"$PROJECT_ROOT/scripts/update-runtime-classpath.sh"

if [[ ! -f "$target_car" || ! -f "$warehouse_car" ]]; then
  echo "Current CAR or local warehouse CAR is missing." >&2
  exit 1
fi
if ! cmp -s "$target_car" "$warehouse_car"; then
  echo "Local warehouse CAR does not match the current project CAR." >&2
  exit 1
fi

runtime_bundle="$(mktemp -d "$PROJECT_ROOT/target/ks14-runtime-dev.XXXXXX")"
"$PROJECT_ROOT/scripts/demo/prepare-runtime-dev-bundle.py" \
  --runtime-classpath "$PROJECT_ROOT/target/cncf.d/runtime-classpath.txt" \
  --output "$runtime_bundle" \
  --container-root "/workspace/runtime-dev"
export TEXTUS_SIE_RUNTIME_DEV_BUNDLE="$runtime_bundle"
export TEXTUS_RUNTIME_DEV_DIR="/workspace/runtime-dev"

owned_cncf="true"
"$SCRIPT_DIR/start-full-stack.sh"
wait_for_server
"$PROJECT_ROOT/scripts/demo/probe-packaged-car-routes.py" --base-url "$BASE_URL"

provider_state_owned="true"
cleanup_provider_state
"$PROJECT_ROOT/scripts/demo/probe-bok-knowledge.py" \
  --base-url "$BASE_URL" \
  --source-base-uri "file:///workspace/demo/knowledge-source/"
cleanup_provider_state
provider_state_owned="false"

(
  cd "$KS14_DIR"
  docker compose --profile server rm -sf cncf >/dev/null
)
owned_cncf="false"
rm -rf "$runtime_bundle"
runtime_bundle=""
if curl -fsS "$BASE_URL/web" >/dev/null 2>&1; then
  echo "The packaged-CAR server still responds after owned-container cleanup." >&2
  exit 1
fi

trap - EXIT INT TERM
echo "car=$car_selector warehouse=$WAREHOUSE runtime=project-classpath mcp_probe=shared cleanup=complete"
echo "SIE_PACKAGED_CAR_MCP_OK"
