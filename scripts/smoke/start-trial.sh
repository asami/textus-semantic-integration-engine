#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
CBD_ROOT="${TEXTUS_CBD_SUPPORT_ROOT:-$(cd "$PROJECT_ROOT/.." && pwd)/textus-cbd-support}"
TEXTUS_BOK_ROOT="${TEXTUS_BOK_ROOT:-$(cd "$PROJECT_ROOT/.." && pwd)/textus-bok}"
BOK_ROOT="${TEXTUS_SMOKE_BOK_ROOT:-}"
RUNTIME_DIR="${TEXTUS_SMOKE_RUNTIME_DIR:-$PROJECT_ROOT/target/smoke-trial}"
BOK_PORT="${TEXTUS_SMOKE_BOK_PORT:-19531}"
SIE_PORT="${TEXTUS_SMOKE_SIE_PORT:-18006}"
CBD_PORT="${TEXTUS_SMOKE_CBD_PORT:-19534}"
VIRTUAL_START_AT="${TEXTUS_SMOKE_VIRTUAL_START_AT:-}"
STATE_FILE="$RUNTIME_DIR/state.env"
BOK_SAR_RUN_DIR="$RUNTIME_DIR/bok-sar"
BOK_SAR_LAUNCH_LABEL="${TEXTUS_SMOKE_BOK_SAR_LAUNCH_LABEL:-org.textus.bok-smoke-trial}"
BOK_HTTP_LAUNCH_LABEL="${TEXTUS_SMOKE_BOK_HTTP_LAUNCH_LABEL:-org.textus.bok-http-smoke-trial}"
CBD_LAUNCH_LABEL="${TEXTUS_SMOKE_CBD_LAUNCH_LABEL:-org.textus.cbd-smoke-trial}"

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
if [[ ! -x "$TEXTUS_BOK_ROOT/scripts/run-bok-codex-sar.sh" ]]; then
  echo "Textus BoK SAR runner is missing below: $TEXTUS_BOK_ROOT" >&2
  exit 1
fi
BOK_GENERATION="sha256-$(
  {
    (
      cd "$BOK_ROOT"
      find metadata rdf -type f | LC_ALL=C sort | while IFS= read -r path; do
        printf '%s\n' "$path"
        shasum -a 256 "$path" | awk '{print $1}'
      done
    )
    printf '%s\n' "textus-bok:BokSourceReader.scala"
    shasum -a 256 \
      "$TEXTUS_BOK_ROOT/src/main/scala/org/simplemodeling/textus/bok/runtime/BokSourceReader.scala" |
      awk '{print $1}'
  } |
    shasum -a 256 |
    awk '{print $1}'
)"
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
sar_started="false"
cbd_options=(
  "--textus.cbd.catalog.allowed-origins=http://127.0.0.1:$BOK_PORT"
  "--textus.cbd.catalogs=knowledgehub=http://127.0.0.1:$BOK_PORT/"
)
if [[ -n "$VIRTUAL_START_AT" ]]; then
  cbd_options+=("--textus.clock.virtual-start-at=$VIRTUAL_START_AT")
fi

cleanup_started() {
  launchctl remove "$BOK_HTTP_LAUNCH_LABEL" >/dev/null 2>&1 || true
  launchctl remove "$CBD_LAUNCH_LABEL" >/dev/null 2>&1 || true
  for pid in "$cbd_pid" "$bok_pid"; do
    if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
      wait "$pid" 2>/dev/null || true
    fi
  done
  if [[ "$sar_started" == "true" ]]; then
    TEXTUS_BOK_CODEX_RUN_DIR="$BOK_SAR_RUN_DIR" \
      TEXTUS_BOK_CODEX_LAUNCH_LABEL="$BOK_SAR_LAUNCH_LABEL" \
      CNCF_SERVER_PORT="$SIE_PORT" \
      CNCF_HTTP_BASEURL="http://127.0.0.1:$SIE_PORT" \
      "$TEXTUS_BOK_ROOT/scripts/run-bok-codex-sar.sh" stop || true
  fi
  rm -f "$STATE_FILE"
}
trap cleanup_started ERR INT TERM

"$PROJECT_ROOT/docker/ks-14/scripts/start-stores.sh"
"$PROJECT_ROOT/docker/ks-14/scripts/check-stores.sh"
"$CBD_ROOT/scripts/update-runtime-classpath.sh"

launchctl remove "$BOK_HTTP_LAUNCH_LABEL" >/dev/null 2>&1 || true
launchctl submit \
  -l "$BOK_HTTP_LAUNCH_LABEL" \
  -o "$RUNTIME_DIR/bok-http.log" \
  -e "$RUNTIME_DIR/bok-http.log" \
  -- /usr/bin/python3 -m http.server "$BOK_PORT" --bind 127.0.0.1 --directory "$BOK_ROOT"
for _ in {1..30}; do
  bok_pid="$(lsof -tiTCP:"$BOK_PORT" -sTCP:LISTEN | head -1 || true)"
  [[ -n "$bok_pid" ]] && break
  sleep 0.25
done
if [[ -z "$bok_pid" ]]; then
  echo "Generated BoK HTTP source did not start on port $BOK_PORT." >&2
  cleanup_started
  exit 1
fi

env \
  CNCF_SERVER_PORT="$SIE_PORT" \
  CNCF_HTTP_BASEURL="http://127.0.0.1:$SIE_PORT" \
  TEXTUS_BOK_CODEX_RUN_DIR="$BOK_SAR_RUN_DIR" \
  TEXTUS_BOK_CODEX_LAUNCH_LABEL="$BOK_SAR_LAUNCH_LABEL" \
  TEXTUS_BOK_CODEX_FIXTURE_ROOT="$BOK_ROOT" \
  TEXTUS_BOK_CODEX_VIRTUAL_START_AT="$VIRTUAL_START_AT" \
  TEXTUS_BOK_CODEX_PROBE_QUERY="technology:rdf" \
  TEXTUS_BOK_CODEX_PROBE_CATEGORY="technology" \
  TEXTUS_BOK_CODEX_PROBE_SOURCE_ID="actual-bok-smoke" \
  TEXTUS_BOK_CODEX_PROBE_DATASET_ID="actual-bok-smoke" \
  TEXTUS_BOK_CODEX_PROBE_GENERATION="$BOK_GENERATION" \
  TEXTUS_SIE_RDF_DB="fuseki" \
  TEXTUS_SIE_VECTOR_DB="chroma" \
  TEXTUS_SIE_ROOT="$PROJECT_ROOT" \
  "$TEXTUS_BOK_ROOT/scripts/run-bok-codex-sar.sh" start
sar_started="true"
sie_pid="$(cat "$BOK_SAR_RUN_DIR/server.pid")"

launchctl remove "$CBD_LAUNCH_LABEL" >/dev/null 2>&1 || true
: >"$RUNTIME_DIR/cbd.log"
launchctl submit \
  -l "$CBD_LAUNCH_LABEL" \
  -o "$RUNTIME_DIR/cbd.log" \
  -e "$RUNTIME_DIR/cbd.log" \
  -- /usr/bin/env \
    "PATH=${JAVA_HOME:+$JAVA_HOME/bin:}$PATH" \
    "HOME=$HOME" \
    ${JAVA_HOME:+"JAVA_HOME=$JAVA_HOME"} \
    "CNCF_SERVER_PORT=$CBD_PORT" \
    "CNCF_HTTP_BASEURL=http://127.0.0.1:$CBD_PORT" \
    "$SCRIPT_DIR/serve-cbd-trial.sh" "$CBD_ROOT" "${cbd_options[@]}"
for _ in {1..480}; do
  cbd_pid="$(lsof -tiTCP:"$CBD_PORT" -sTCP:LISTEN | head -1 || true)"
  [[ -n "$cbd_pid" ]] && break
  sleep 0.25
done
if [[ -z "$cbd_pid" ]]; then
  echo "CBD Support did not start on port $CBD_PORT." >&2
  cleanup_started
  exit 1
fi

cat >"$STATE_FILE" <<EOF
BOK_PID=$bok_pid
SIE_PID=$sie_pid
CBD_PID=$cbd_pid
BOK_PORT=$BOK_PORT
SIE_PORT=$SIE_PORT
CBD_PORT=$CBD_PORT
BOK_ROOT=$BOK_ROOT
CBD_ROOT=$CBD_ROOT
TEXTUS_BOK_ROOT=$TEXTUS_BOK_ROOT
BOK_SAR_RUN_DIR=$BOK_SAR_RUN_DIR
BOK_SAR_LAUNCH_LABEL=$BOK_SAR_LAUNCH_LABEL
BOK_HTTP_LAUNCH_LABEL=$BOK_HTTP_LAUNCH_LABEL
CBD_LAUNCH_LABEL=$CBD_LAUNCH_LABEL
WALL_STARTED_AT=$(date -u +%Y-%m-%dT%H:%M:%SZ)
VIRTUAL_START_AT=$VIRTUAL_START_AT
BOK_GENERATION=$BOK_GENERATION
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

"$TEXTUS_BOK_ROOT/scripts/probe-actual-bok.py" \
  --base-url "http://127.0.0.1:$SIE_PORT" \
  --source-root "$BOK_ROOT" \
  --source-uri "$(cd "$BOK_ROOT" && pwd -P | sed 's#^#file://#')/" \
  --generation "$BOK_GENERATION"
"$SCRIPT_DIR/probe-cbd-handoff.py" --base-url "http://127.0.0.1:$CBD_PORT"

trap - ERR INT TERM
echo "BoK/SIE federation MCP: http://127.0.0.1:$SIE_PORT/mcp"
echo "CBD MCP: http://127.0.0.1:$CBD_PORT/mcp"
if [[ -n "$VIRTUAL_START_AT" ]]; then
  echo "CNCF virtual start: $VIRTUAL_START_AT"
fi
echo "State: $STATE_FILE"
echo "BOK_SIE_OPERATIONAL_SMOKE_TRIAL_READY"
