#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
RUNTIME_DIR="${TEXTUS_SMOKE_RUNTIME_DIR:-$PROJECT_ROOT/target/smoke-trial}"
STATE_FILE="$RUNTIME_DIR/state.env"

if [[ ! -f "$STATE_FILE" ]]; then
  echo "Smoke trial is not running: $STATE_FILE"
  exit 0
fi
# shellcheck disable=SC1090
source "$STATE_FILE"
: "${BOK_HTTP_LAUNCH_LABEL:=org.textus.bok-http-smoke-trial}"
: "${CBD_LAUNCH_LABEL:=org.textus.cbd-smoke-trial}"

launchctl remove "$BOK_HTTP_LAUNCH_LABEL" >/dev/null 2>&1 || true
launchctl remove "$CBD_LAUNCH_LABEL" >/dev/null 2>&1 || true

for owned in "CBD:$CBD_PID:$CBD_PORT" "BoK source:$BOK_PID:$BOK_PORT"; do
  name="${owned%%:*}"
  rest="${owned#*:}"
  pid="${rest%%:*}"
  port="${rest##*:}"
  if kill -0 "$pid" 2>/dev/null; then
    command="$(ps -p "$pid" -o command= 2>/dev/null || true)"
    if [[ "$command" != *"$port"* && "$command" != *"$PROJECT_ROOT"* && "$command" != *"$BOK_ROOT"* ]]; then
      echo "Refusing to stop $name process because ownership is no longer recognizable: $pid" >&2
      exit 1
    fi
    kill "$pid"
    wait "$pid" 2>/dev/null || true
  fi
done

TEXTUS_BOK_CODEX_RUN_DIR="$BOK_SAR_RUN_DIR" \
  TEXTUS_BOK_CODEX_LAUNCH_LABEL="$BOK_SAR_LAUNCH_LABEL" \
  CNCF_SERVER_PORT="$SIE_PORT" \
  CNCF_HTTP_BASEURL="http://127.0.0.1:$SIE_PORT" \
  "$TEXTUS_BOK_ROOT/scripts/run-bok-codex-sar.sh" stop

rm -f "$STATE_FILE"
echo "Owned BoK/SIE SAR, CBD, and BoK HTTP smoke processes stopped."
echo "Fuseki and Chroma-compatible stores remain running for reuse."
