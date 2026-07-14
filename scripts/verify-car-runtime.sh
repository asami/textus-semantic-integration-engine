#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
RUNTIME_CLASSPATH_FILE="$PROJECT_ROOT/target/cncf.d/runtime-classpath.txt"
runtime_dir="$(mktemp -d "${TMPDIR:-/tmp}/sie-car-runtime-verify.XXXXXX")"
project_json="$runtime_dir/project.json"

cleanup() {
  rm -rf "$runtime_dir"
}
trap cleanup EXIT INT TERM

if ! command -v ruby >/dev/null 2>&1; then
  echo "Ruby is required to parse project.yaml with its standard YAML parser." >&2
  exit 1
fi

cd "$PROJECT_ROOT"
sbt --batch cozyBuildCar
"$SCRIPT_DIR/update-runtime-classpath.sh"

ruby -ryaml -rjson -e '
data = YAML.safe_load(
  File.read(ARGV[0]),
  permitted_classes: [],
  permitted_symbols: [],
  aliases: false
)
File.write(ARGV[1], JSON.generate(data))
' "$PROJECT_ROOT/project.yaml" "$project_json"

"$SCRIPT_DIR/verify-car-runtime.py" \
  --project-root "$PROJECT_ROOT" \
  --project-json "$project_json" \
  --runtime-classpath "$RUNTIME_CLASSPATH_FILE"

cleanup
trap - EXIT INT TERM

echo "SIE_CAR_RUNTIME_VERIFY_OK"
