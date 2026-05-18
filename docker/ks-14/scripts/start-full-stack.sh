#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
KS14_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

cd "$KS14_DIR"
docker compose --profile server up -d --build fuseki init-fuseki sie-embedding cncf
