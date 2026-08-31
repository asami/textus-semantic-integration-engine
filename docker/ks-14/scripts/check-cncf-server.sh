#!/usr/bin/env bash
set -euo pipefail

CNCF_SERVER_PORT="${CNCF_SERVER_PORT:-18006}"
CNCF_HTTP_BASEURL="${CNCF_HTTP_BASEURL:-http://127.0.0.1:$CNCF_SERVER_PORT}"

curl -fsS "$CNCF_HTTP_BASEURL/web" >/dev/null

echo "KS-14 CNCF server is reachable."
