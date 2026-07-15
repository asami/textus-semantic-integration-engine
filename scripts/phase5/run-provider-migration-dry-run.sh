#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
KS14_DIR="$PROJECT_ROOT/docker/ks-14"
PORT="${TEXTUS_SIE_MIGRATION_DRY_RUN_PORT:-19537}"
BASE_URL="http://127.0.0.1:$PORT"
COLLECTION="${TEXTUS_SIE_MIGRATION_DRY_RUN_COLLECTION:-simplemodeling-v2-dry-run}"
DATASET_ID="${TEXTUS_SIE_MIGRATION_DRY_RUN_DATASET_ID:-urn:textus:sie:dry-run:ks14}"
RUNTIME_DIR="$PROJECT_ROOT/target/phase5-migration-dry-run"
PID_FILE="$RUNTIME_DIR/server.pid"
LOG_FILE="$RUNTIME_DIR/server.log"

if [[ "$DATASET_ID" != urn:textus:sie:dry-run:* ]]; then
  printf '%s\n' "Dry-run dataset ID must start with urn:textus:sie:dry-run:." >&2
  exit 2
fi

if lsof -nP -iTCP:"$PORT" -sTCP:LISTEN >/dev/null 2>&1; then
  printf '%s\n' "Refusing to reuse listener on port $PORT." >&2
  exit 2
fi

cleanup() {
  if [[ -f "$PID_FILE" ]]; then
    pid="$(<"$PID_FILE")"
    if kill -0 "$pid" >/dev/null 2>&1; then
      kill "$pid"
      wait "$pid" 2>/dev/null || true
    fi
    rm -f "$PID_FILE"
  fi
}
trap cleanup EXIT

wait_for_http() {
  local url="$1"
  local name="$2"
  for _ in $(seq 1 120); do
    if curl --fail --silent "$url" >/dev/null 2>&1; then
      return 0
    fi
    sleep 1
  done
  printf '%s\n' "Timed out waiting for $name at $url." >&2
  return 1
}

mkdir -p "$RUNTIME_DIR"
"$KS14_DIR/scripts/start-stores.sh"
wait_for_http "http://127.0.0.1:9030/ds" "Fuseki"
wait_for_http "http://127.0.0.1:8081/api/v1/heartbeat" "Chroma-compatible embedding store"
"$KS14_DIR/scripts/check-stores.sh"

(
  export CNCF_SERVER_PORT="$PORT"
  export CNCF_HTTP_BASEURL="$BASE_URL"
  export TEXTUS_SIE_CHROMA_COLLECTION="$COLLECTION"
  exec "$KS14_DIR/scripts/run-server-local.sh"
) >"$LOG_FILE" 2>&1 &
printf '%s' "$!" >"$PID_FILE"

for _ in $(seq 1 120); do
  if curl --fail --silent "$BASE_URL/openapi.json" >/dev/null 2>&1; then
    break
  fi
  if ! kill -0 "$(<"$PID_FILE")" >/dev/null 2>&1; then
    cat "$LOG_FILE" >&2
    exit 1
  fi
  sleep 1
done

if ! curl --fail --silent "$BASE_URL/openapi.json" >/dev/null 2>&1; then
  printf '%s\n' "Timed out waiting for the owned SIE server." >&2
  exit 1
fi

"$SCRIPT_DIR/provider-migration-dry-run.py" \
  --base-url "$BASE_URL" \
  --collection "$COLLECTION" \
  --dataset-id "$DATASET_ID"

printf '%s\n' "SIE_PROVIDER_MIGRATION_LIFECYCLE_OK"
