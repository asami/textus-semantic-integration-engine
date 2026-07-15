#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
CBD_ROOT="${TEXTUS_CBD_SUPPORT_ROOT:-$(cd "$PROJECT_ROOT/.." && pwd)/textus-cbd-support}"
BOK_ROOT="${TEXTUS_SMOKE_BOK_ROOT:-}"
RUNTIME_DIR="${TEXTUS_SMOKE_RUNTIME_DIR:-$PROJECT_ROOT/target/smoke-trial}"
BOK_PORT="${TEXTUS_SMOKE_BOK_PORT:-19531}"
SIE_PORT="${TEXTUS_SMOKE_SIE_PORT:-19532}"
CBD_PORT="${TEXTUS_SMOKE_CBD_PORT:-19534}"
VIRTUAL_START_AT="${TEXTUS_SMOKE_VIRTUAL_START_AT:-}"
STATE_FILE="$RUNTIME_DIR/state.env"
CLOCK_ARGS=()

if [[ -n "$VIRTUAL_START_AT" ]]; then
  CLOCK_ARGS+=("--textus.clock.virtual-start-at=$VIRTUAL_START_AT")
fi

if [[ -z "$BOK_ROOT" ]]; then
  echo "TEXTUS_SMOKE_BOK_ROOT must identify a generated BoK site." >&2
  exit 1
fi
if [[ ! -f "$BOK_ROOT/metadata/cncf/knowledge-source.json" ]]; then
  echo "Actual BoK KnowledgeSource manifest is missing below: $BOK_ROOT" >&2
  exit 1
fi
if [[ ! -x "$CBD_ROOT/scripts/run-server.sh" ]]; then
  echo "CBD Support server script is missing below: $CBD_ROOT" >&2
  exit 1
fi
if [[ -f "$STATE_FILE" ]]; then
  echo "Smoke trial state already exists: $STATE_FILE" >&2
  echo "Run scripts/smoke/check-trial.sh or scripts/smoke/stop-trial.sh." >&2
  exit 1
fi

for port in "$BOK_PORT" "$SIE_PORT" "$CBD_PORT"; do
  if lsof -nP -iTCP:"$port" -sTCP:LISTEN >/dev/null 2>&1; then
    echo "Smoke trial port is already in use: $port" >&2
    exit 1
  fi
done

mkdir -p "$RUNTIME_DIR"
bok_pid=""
sie_pid=""
cbd_pid=""

cleanup_started() {
  for pid in "$cbd_pid" "$sie_pid" "$bok_pid"; do
    if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
      wait "$pid" 2>/dev/null || true
    fi
  done
  rm -f "$STATE_FILE"
}
trap cleanup_started ERR INT TERM

"$PROJECT_ROOT/docker/ks-14/scripts/start-stores.sh"
"$PROJECT_ROOT/docker/ks-14/scripts/check-stores.sh"
"$CBD_ROOT/scripts/update-runtime-classpath.sh"

nohup python3 -m http.server "$BOK_PORT" --bind 127.0.0.1 --directory "$BOK_ROOT" \
  >"$RUNTIME_DIR/bok-http.log" 2>&1 </dev/null &
bok_pid=$!

nohup env \
  CNCF_SERVER_PORT="$SIE_PORT" \
  CNCF_HTTP_BASEURL="http://127.0.0.1:$SIE_PORT" \
  "$PROJECT_ROOT/docker/ks-14/scripts/run-server-local.sh" "${CLOCK_ARGS[@]}" \
  >"$RUNTIME_DIR/sie.log" 2>&1 </dev/null &
sie_pid=$!

nohup bash -c '
  cd "$1"
  shift
  exec "$@"
' smoke-cbd "$CBD_ROOT" \
  env \
    CNCF_SERVER_PORT="$CBD_PORT" \
    CNCF_HTTP_BASEURL="http://127.0.0.1:$CBD_PORT" \
    TEXTUS_CBD_CATALOG_ALLOWED_ORIGINS="http://127.0.0.1:$BOK_PORT" \
    TEXTUS_CBD_CATALOGS="knowledgehub=http://127.0.0.1:$BOK_PORT/" \
    TEXTUS_CBD_SIE_ALLOWED_ORIGINS="http://127.0.0.1:$SIE_PORT" \
    TEXTUS_CBD_SIE_BOK_ROUTES="semantic=http://127.0.0.1:$SIE_PORT/mcp" \
    "$CBD_ROOT/scripts/run-server.sh" \
    "${CLOCK_ARGS[@]}" \
  >"$RUNTIME_DIR/cbd.log" 2>&1 </dev/null &
cbd_pid=$!

cat >"$STATE_FILE" <<EOF
BOK_PID=$bok_pid
SIE_PID=$sie_pid
CBD_PID=$cbd_pid
BOK_PORT=$BOK_PORT
SIE_PORT=$SIE_PORT
CBD_PORT=$CBD_PORT
BOK_ROOT=$BOK_ROOT
CBD_ROOT=$CBD_ROOT
WALL_STARTED_AT=$(date -u +%Y-%m-%dT%H:%M:%SZ)
VIRTUAL_START_AT=$VIRTUAL_START_AT
EOF

wait_http() {
  local url="$1"
  local pid="$2"
  local deadline=$((SECONDS + 120))
  while (( SECONDS < deadline )); do
    if ! kill -0 "$pid" 2>/dev/null; then
      echo "Owned smoke process exited before becoming ready: $url" >&2
      return 1
    fi
    if curl -fsS "$url" >/dev/null 2>&1; then
      return 0
    fi
    sleep 1
  done
  echo "Timed out waiting for smoke endpoint: $url" >&2
  return 1
}

wait_http "http://127.0.0.1:$BOK_PORT/metadata/cncf/knowledge-source.json" "$bok_pid"
wait_http "http://127.0.0.1:$SIE_PORT/openapi.json" "$sie_pid"
wait_http "http://127.0.0.1:$CBD_PORT/openapi.json" "$cbd_pid"

"$SCRIPT_DIR/probe-actual-bok.py" \
  --base-url "http://127.0.0.1:$SIE_PORT" \
  --source-root "$BOK_ROOT" \
  --source-base-url "http://127.0.0.1:$BOK_PORT/"
"$SCRIPT_DIR/probe-cbd-handoff.py" --base-url "http://127.0.0.1:$CBD_PORT"

trap - ERR INT TERM
echo "SIE MCP: http://127.0.0.1:$SIE_PORT/mcp"
echo "CBD MCP: http://127.0.0.1:$CBD_PORT/mcp"
if [[ -n "$VIRTUAL_START_AT" ]]; then
  echo "CNCF virtual start: $VIRTUAL_START_AT"
fi
echo "State: $STATE_FILE"
echo "SIE_OPERATIONAL_SMOKE_TRIAL_READY"
