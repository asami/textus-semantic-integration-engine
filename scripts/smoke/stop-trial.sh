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

for owned in "CBD:$CBD_PID:$CBD_PORT" "SIE:$SIE_PID:$SIE_PORT" "BoK:$BOK_PID:$BOK_PORT"; do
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

rm -f "$STATE_FILE"
echo "Owned SIE, CBD, and BoK HTTP smoke processes stopped."
echo "Fuseki and Chroma-compatible stores remain running for reuse."
