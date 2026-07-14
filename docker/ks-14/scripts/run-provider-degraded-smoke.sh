#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"

CNCF_SERVER_PORT="${CNCF_SERVER_PORT:-19533}"
CNCF_HTTP_BASEURL="${CNCF_HTTP_BASEURL:-http://127.0.0.1:$CNCF_SERVER_PORT}"
UNAVAILABLE_FUSEKI_ENDPOINT="${UNAVAILABLE_FUSEKI_ENDPOINT:-http://127.0.0.1:19031}"
CHROMA_ENDPOINT="${TEXTUS_SIE_CHROMA_ENDPOINT:-http://127.0.0.1:8081}"
STARTUP_TIMEOUT_SECONDS="${SIE_DEGRADED_STARTUP_TIMEOUT_SECONDS:-90}"

case "$CNCF_HTTP_BASEURL" in
  http://127.0.0.1:* | http://localhost:*) ;;
  *)
    echo "The degraded-provider smoke requires a loopback CNCF base URL: $CNCF_HTTP_BASEURL" >&2
    exit 1
    ;;
esac

case "$UNAVAILABLE_FUSEKI_ENDPOINT" in
  http://127.0.0.1:* | http://localhost:*) ;;
  *)
    echo "The unavailable Fuseki endpoint must be a loopback URL: $UNAVAILABLE_FUSEKI_ENDPOINT" >&2
    exit 1
    ;;
esac

runtime_dir="$(mktemp -d "${TMPDIR:-/tmp}/sie-provider-degraded.XXXXXX")"
server_log="$runtime_dir/server.log"
server_pid=""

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

if curl -fsS "$UNAVAILABLE_FUSEKI_ENDPOINT" >/dev/null 2>&1; then
  echo "The designated unavailable Fuseki endpoint is responding: $UNAVAILABLE_FUSEKI_ENDPOINT" >&2
  exit 1
fi

"$SCRIPT_DIR/start-stores.sh"
for _ in $(seq 1 60); do
  if curl -fsS "$CHROMA_ENDPOINT/api/v1/heartbeat" >/dev/null 2>&1; then
    break
  fi
  sleep 1
done
if ! curl -fsS "$CHROMA_ENDPOINT/api/v1/heartbeat" >/dev/null 2>&1; then
  echo "Chroma-compatible embedding store is unavailable at $CHROMA_ENDPOINT." >&2
  exit 1
fi

TEXTUS_SIE_RDF_DB=fuseki \
TEXTUS_SIE_VECTOR_DB=chroma \
TEXTUS_SIE_FUSEKI_ENDPOINT="$UNAVAILABLE_FUSEKI_ENDPOINT" \
TEXTUS_SIE_CHROMA_ENDPOINT="$CHROMA_ENDPOINT" \
TEXTUS_SIE_PROVIDER_TIMEOUT_SECONDS=1 \
CNCF_SERVER_PORT="$CNCF_SERVER_PORT" \
CNCF_HTTP_BASEURL="$CNCF_HTTP_BASEURL" \
  "$SCRIPT_DIR/run-server-local.sh" >"$server_log" 2>&1 &
server_pid=$!

deadline=$((SECONDS + STARTUP_TIMEOUT_SECONDS))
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

if ! "$PROJECT_ROOT/scripts/demo/probe-provider-degraded.py" \
  --base-url "$CNCF_HTTP_BASEURL"; then
  show_server_log
  exit 1
fi

if ! cleanup; then
  echo "Failed to clean the degraded-provider smoke runtime." >&2
  exit 1
fi
trap - EXIT

echo "KS14_PROVIDER_DEGRADED_OK"
