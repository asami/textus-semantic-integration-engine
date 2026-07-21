#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
TEXTUS_BOK_ROOT="${TEXTUS_BOK_ROOT:-$(cd "$PROJECT_ROOT/.." && pwd)/textus-bok}"
BOK_SAR_RUNNER="$TEXTUS_BOK_ROOT/scripts/run-bok-codex-sar.sh"
CNCF_SERVER_PORT="${CNCF_SERVER_PORT:-18005}"
ACTION="${1:-start}"

if [[ ! -x "$BOK_SAR_RUNNER" ]]; then
  echo "Textus BoK operational SAR runner is missing: $BOK_SAR_RUNNER" >&2
  echo "Set TEXTUS_BOK_ROOT to the textus-bok checkout." >&2
  exit 1
fi

case "$ACTION" in
  start | stop | restart | status) ;;
  *)
    echo "Usage: $0 {start|stop|restart|status}" >&2
    exit 2
    ;;
esac

echo "Delegating BoK MCP operation to Textus BoK at port $CNCF_SERVER_PORT."
exec env \
  CNCF_SERVER_PORT="$CNCF_SERVER_PORT" \
  CNCF_HTTP_BASEURL="${CNCF_HTTP_BASEURL:-http://127.0.0.1:$CNCF_SERVER_PORT}" \
  "$BOK_SAR_RUNNER" "$ACTION"
