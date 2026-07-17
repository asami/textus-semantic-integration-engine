#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"

CNCF_SERVER_PORT="${CNCF_SERVER_PORT:-19532}"
CNCF_HTTP_BASEURL="${CNCF_HTTP_BASEURL:-http://127.0.0.1:$CNCF_SERVER_PORT}"
SIE_MCP_DEMO_STARTUP_TIMEOUT_SECONDS="${SIE_MCP_DEMO_STARTUP_TIMEOUT_SECONDS:-90}"

case "$CNCF_HTTP_BASEURL" in
  http://127.0.0.1:* | http://localhost:*) ;;
  *)
    echo "The local MCP demo requires a loopback HTTP base URL: $CNCF_HTTP_BASEURL" >&2
    exit 1
    ;;
esac

runtime_dir="$(mktemp -d "${TMPDIR:-/tmp}/sie-local-mcp-demo.XXXXXX")"
server_log="$runtime_dir/server.log"
server_pid=""
knowledge_source_root="$PROJECT_ROOT/demo/knowledge-source"

cleanup() {
  local cleanup_failed=false
  if [[ -n "$server_pid" ]] && kill -0 "$server_pid" >/dev/null 2>&1; then
    kill "$server_pid" >/dev/null 2>&1 || true
    for _ in {1..50}; do
      if ! kill -0 "$server_pid" >/dev/null 2>&1; then
        break
      fi
      sleep 0.1
    done
    if kill -0 "$server_pid" >/dev/null 2>&1; then
      kill -KILL "$server_pid" >/dev/null 2>&1 || true
    fi
  fi
  if [[ -n "$server_pid" ]]; then
    wait "$server_pid" >/dev/null 2>&1 || true
    if kill -0 "$server_pid" >/dev/null 2>&1; then
      cleanup_failed=true
    else
      server_pid=""
    fi
  fi
  if ! rm -rf "$runtime_dir"; then
    cleanup_failed=true
  fi
  if [[ -e "$runtime_dir" ]]; then
    cleanup_failed=true
  fi
  [[ "$cleanup_failed" == "false" ]]
}

show_server_log() {
  if [[ -s "$server_log" ]]; then
    echo "CNCF server log:" >&2
    tail -n 80 "$server_log" >&2
  fi
}

trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

if curl -fsS "$CNCF_HTTP_BASEURL/openapi.json" >/dev/null 2>&1; then
  echo "A server is already responding at $CNCF_HTTP_BASEURL; refusing to reuse an unowned process." >&2
  exit 1
fi

if [[ ! -d "$knowledge_source_root" ]]; then
  echo "The checked-in BoK knowledge source is missing: $knowledge_source_root" >&2
  exit 1
fi

"$PROJECT_ROOT/scripts/update-runtime-classpath.sh"

CNCF_SERVER_PORT="$CNCF_SERVER_PORT" \
CNCF_HTTP_BASEURL="$CNCF_HTTP_BASEURL" \
  "$PROJECT_ROOT/scripts/run-server.sh" \
    "--textus.resource.url.file.roots=$knowledge_source_root" \
    "--textus.sie.rdf-db=in-memory" \
    "--textus.sie.vector-db=in-memory" >"$server_log" 2>&1 &
server_pid=$!

deadline=$((SECONDS + SIE_MCP_DEMO_STARTUP_TIMEOUT_SECONDS))
server_ready=false
while ((SECONDS < deadline)); do
  if curl -fsS "$CNCF_HTTP_BASEURL/openapi.json" >/dev/null 2>&1; then
    server_ready=true
    break
  fi
  if ! kill -0 "$server_pid" >/dev/null 2>&1; then
    echo "The CNCF server exited before readiness." >&2
    show_server_log
    exit 1
  fi
  sleep 0.5
done

if [[ "$server_ready" != "true" ]]; then
  echo "Timed out waiting for the CNCF server at $CNCF_HTTP_BASEURL." >&2
  show_server_log
  exit 1
fi

if ! "$SCRIPT_DIR/probe-bok-knowledge.py" --base-url "$CNCF_HTTP_BASEURL"; then
  show_server_log
  exit 1
fi

if ! cleanup; then
  echo "Failed to clean the local MCP demo runtime." >&2
  exit 1
fi
trap - EXIT

echo "SIE_MCP_DEMO_OK"
