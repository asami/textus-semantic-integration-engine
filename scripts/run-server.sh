#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=cncf-common.sh
source "$SCRIPT_DIR/cncf-common.sh"

if [[ ! -s "$CNCF_RUNTIME_CLASSPATH_FILE" ]]; then
  echo "Runtime classpath is not prepared." >&2
  echo "Run: $SCRIPT_DIR/update-runtime-classpath.sh" >&2
  exit 1
fi

sample_classpath="$(cat "$CNCF_RUNTIME_CLASSPATH_FILE")"

# The CNCF launcher resolves --textus.* options before selecting the server
# command. Keep caller supplied server arguments separate from those settings.
runtime_config_args=()
server_args=()
for argument in "$@"; do
  case "$argument" in
    --textus.*)
      runtime_config_args+=("$argument")
      ;;
    *)
      server_args+=("$argument")
      ;;
  esac
done

command=(
  java
  "-Dcncf.server.port=$CNCF_SERVER_PORT"
  "-Dcncf.http.baseurl=$CNCF_HTTP_BASEURL"
  -cp
  "$sample_classpath"
  "$CNCF_MAIN_CLASS"
)
command+=("${CNCF_COMMON_ARGS[@]}")
if (( ${#runtime_config_args[@]} > 0 )); then
  command+=("${runtime_config_args[@]}")
fi
command+=(server)
if (( ${#server_args[@]} > 0 )); then
  command+=("${server_args[@]}")
fi

exec "${command[@]}"
