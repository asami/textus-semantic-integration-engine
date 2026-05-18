#!/usr/bin/env bash
set -euo pipefail

curl -fsS http://127.0.0.1:19532/web >/dev/null

echo "KS-14 CNCF server is reachable."
