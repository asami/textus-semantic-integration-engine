#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
KS14_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
BASE_URL="${CNCF_HTTP_BASEURL:-http://127.0.0.1:${CNCF_SERVER_PORT:-19532}}"
CHROMA_COLLECTION="${TEXTUS_SIE_CHROMA_COLLECTION:-simplemodeling}"
export TEXTUS_SIE_EMBEDDING_PROTOCOL_VERSION="${TEXTUS_SIE_EMBEDDING_PROTOCOL_VERSION:-textus.sie.embedding.v1}"
export TEXTUS_SIE_EMBEDDING_MODEL="${TEXTUS_SIE_EMBEDDING_MODEL:-deterministic-sha256-v1}"
export TEXTUS_SIE_EMBEDDING_DIMENSIONS="${TEXTUS_SIE_EMBEDDING_DIMENSIONS:-128}"
export TEXTUS_SIE_EMBEDDING_REQUEST_BATCH_SIZE="${TEXTUS_SIE_EMBEDDING_REQUEST_BATCH_SIZE:-128}"
export TEXTUS_SIE_EMBEDDING_TIMEOUT_SECONDS="${TEXTUS_SIE_EMBEDDING_TIMEOUT_SECONDS:-30}"
RUNTIME_DIR="$KS14_DIR/.runtime"
SERVER_LOG="$RUNTIME_DIR/server.log"
SERVER_PID_FILE="$RUNTIME_DIR/server.pid"
server_pid=""

mkdir -p "$RUNTIME_DIR"
rm -f "$SERVER_PID_FILE"

cleanup() {
  if [[ -n "$server_pid" ]]; then
    kill "$server_pid" >/dev/null 2>&1 || true
    wait "$server_pid" >/dev/null 2>&1 || true
  fi
  rm -f "$SERVER_PID_FILE"
}
trap cleanup EXIT INT TERM

wait_for_http() {
  local url="$1"
  local name="$2"
  for _ in $(seq 1 180); do
    if curl -fsS "$url" >/dev/null 2>&1; then
      return 0
    fi
    if [[ -n "$server_pid" ]] && ! kill -0 "$server_pid" >/dev/null 2>&1; then
      echo "The owned CNCF server exited before $name became ready." >&2
      if [[ -s "$SERVER_LOG" ]]; then
        tail -n 80 "$SERVER_LOG" >&2
      fi
      return 1
    fi
    sleep 1
  done
  echo "Timed out waiting for $name at $url" >&2
  return 1
}

"$SCRIPT_DIR/start-stores.sh"
wait_for_http "http://127.0.0.1:9030/ds" "Fuseki"
wait_for_http "http://127.0.0.1:8081/api/v1/heartbeat" "Chroma-compatible embedding store"
"$SCRIPT_DIR/check-stores.sh"
"$SCRIPT_DIR/import-vector-provider.sh"

if curl -fsS "$BASE_URL/web" >/dev/null 2>&1; then
  echo "A server is already responding at $BASE_URL; refusing to reuse an unowned process." >&2
  exit 1
fi

"$SCRIPT_DIR/run-server-local.sh" >"$SERVER_LOG" 2>&1 &
server_pid=$!
echo "$server_pid" > "$SERVER_PID_FILE"

wait_for_http "$BASE_URL/web" "CNCF server"

paper_out="$(curl -fsS -X POST \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data-urlencode 'title=Knowledge Import Paper Decoded' \
  --data-urlencode 'authors=Alice Example' \
  --data-urlencode 'publicationIdentity=https://example.test/papers/knowledge-import-decoded' \
  --data-urlencode 'abstract=Knowledge import connects InformationSpace to KnowledgeSpace.' \
  --data-urlencode 'keywords=KnowledgeSpace,InformationSpace' \
  --data-urlencode 'resolveValue=KnowledgeSpace' \
  --data-urlencode 'registerKnowledgeSpace=true' \
  "$BASE_URL/rest/v1/semantic-integration-engine/information-import/run-paper-flow" 2>&1)"

printf '%s' "$paper_out" | python3 -c '
import json, sys
data=json.load(sys.stdin)
assert str(data["publication_state"]).lower() == "published", data
assert data["knowledge_space_state"] == "ready", data
print("paper_flow=published knowledge_space=ready frame=%s" % data["knowledge_frame_id"])
'

query_out="$(curl -fsS -X POST \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data-urlencode 'text=Knowledge Import Paper Decoded' \
  --data-urlencode 'limit=5' \
  --data-urlencode 'includeRdf=true' \
  --data-urlencode 'includeKnowledgeFrame=true' \
  --data-urlencode 'registerKnowledgeSpace=true' \
  "$BASE_URL/rest/v1/semantic-integration-engine/semantic-retrieval/query" 2>&1)"
printf '%s' "$query_out" | python3 -c '
import json, sys
data=json.load(sys.stdin)
assert data["knowledge_frame_id"], data
assert data["knowledge_space_state"] == "ready", data
current=[x for x in data.get("results", []) if x.get("metadata") == "domain=paper"]
assert current, data
text=" ".join(x.get("text", "") for x in current)
assert "Knowledge Import Paper Decoded" in text, data
assert "Knowledge%20Import%20Paper%20Decoded" not in text, data
assert "https%3A" not in text, data
print("query=ok knowledge_space=ready frame=%s" % data["knowledge_frame_id"])
'

curl -fsS "$BASE_URL/web/system/admin/information" | grep 'System Information' >/dev/null
curl -fsS "$BASE_URL/web/system/admin/information/SemanticIntegrationEngine" | grep 'Knowledge Import Paper Decoded' >/dev/null
curl -fsS "$BASE_URL/web/system/admin/knowledge" | grep 'System Knowledge' >/dev/null

"$PROJECT_ROOT/scripts/demo/probe-bok-knowledge.py" --base-url "$BASE_URL"
"$PROJECT_ROOT/scripts/demo/probe-html-index-boundary.py" \
  --base-url "$BASE_URL" \
  --chroma-url "http://127.0.0.1:8081" \
  --collection "$CHROMA_COLLECTION" \
  --fuseki-url "http://127.0.0.1:9030/ds"

echo "KI10_SMOKE_OK"
