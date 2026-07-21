#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
RUNTIME_DIR="${TEXTUS_SMOKE_RUNTIME_DIR:-$PROJECT_ROOT/target/smoke-trial}"
STATE_FILE="$RUNTIME_DIR/state.env"

if [[ ! -f "$STATE_FILE" ]]; then
  echo "Smoke trial state is missing: $STATE_FILE" >&2
  exit 1
fi
# shellcheck disable=SC1090
source "$STATE_FILE"

for owned in "BoK source:$BOK_PID" "BoK/SIE SAR:$SIE_PID" "CBD:$CBD_PID"; do
  name="${owned%%:*}"
  pid="${owned##*:}"
  if ! kill -0 "$pid" 2>/dev/null; then
    echo "$name smoke process is not running: $pid" >&2
    exit 1
  fi
done

"$PROJECT_ROOT/docker/ks-14/scripts/check-stores.sh"
curl -fsS "http://127.0.0.1:$SIE_PORT/openapi.json" >/dev/null
curl -fsS "http://127.0.0.1:$CBD_PORT/openapi.json" >/dev/null
"$TEXTUS_BOK_ROOT/scripts/probe-actual-bok.py" \
  --base-url "http://127.0.0.1:$SIE_PORT" \
  --source-root "$BOK_ROOT" \
  --source-uri "$(cd "$BOK_ROOT" && pwd -P | sed 's#^#file://#')/" \
  --generation "$BOK_GENERATION"
"$SCRIPT_DIR/probe-cbd-handoff.py" --base-url "http://127.0.0.1:$CBD_PORT"
echo "BOK_SIE_OPERATIONAL_SMOKE_TRIAL_OK"
