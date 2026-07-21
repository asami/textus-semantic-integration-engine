#!/usr/bin/env bash
set -euo pipefail

CBD_ROOT="${1:?CBD Support project root is required}"
shift

cd "$CBD_ROOT"
exec "$CBD_ROOT/scripts/run-server.sh" "$@"
