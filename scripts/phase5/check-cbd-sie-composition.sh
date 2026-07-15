#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
CBD_SUPPORT_ROOT="${TEXTUS_CBD_SUPPORT_ROOT:-$(cd "$PROJECT_ROOT/.." && pwd)/textus-cbd-support}"
CHECK="$CBD_SUPPORT_ROOT/scripts/check-cbd-sie-sar.sh"

if [[ ! -x "$CHECK" ]]; then
  echo "CBD Support representative SAR check is missing or not executable: $CHECK" >&2
  exit 1
fi

exec env TEXTUS_SIE_ROOT="$PROJECT_ROOT" "$CHECK" --profile baseline
