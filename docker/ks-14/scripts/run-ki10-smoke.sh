#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
KS14_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
BASE_URL="${CNCF_HTTP_BASEURL:-http://127.0.0.1:${CNCF_SERVER_PORT:-19532}}"
RUNTIME_DIR="$KS14_DIR/.runtime"
SERVER_LOG="$RUNTIME_DIR/server.log"
SERVER_PID_FILE="$RUNTIME_DIR/server.pid"

mkdir -p "$RUNTIME_DIR"

cleanup() {
  if [[ -f "$SERVER_PID_FILE" ]]; then
    kill "$(cat "$SERVER_PID_FILE")" >/dev/null 2>&1 || true
    wait "$(cat "$SERVER_PID_FILE")" >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT INT TERM

wait_for_http() {
  local url="$1"
  local name="$2"
  for _ in $(seq 1 180); do
    if curl -fsS "$url" >/dev/null 2>&1; then
      return 0
    fi
    sleep 1
  done
  echo "Timed out waiting for $name at $url" >&2
  return 1
}

"$SCRIPT_DIR/start-stores.sh"
"$SCRIPT_DIR/check-stores.sh"
"$SCRIPT_DIR/import-vector-provider.sh"

if ! curl -fsS "$BASE_URL/web" >/dev/null 2>&1; then
  "$SCRIPT_DIR/run-server-local.sh" >"$SERVER_LOG" 2>&1 &
  echo $! > "$SERVER_PID_FILE"
fi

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
assert data["publication_state"] == "published", data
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
current=[x for x in data.get("results", []) if x.get("source_id") == "information-info-item-1"]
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

tools_json="$(curl -fsS -X POST \
  -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":"tools","method":"tools/list","params":{}}' \
  "$BASE_URL/mcp")"

call_tool_name="$(printf '%s' "$tools_json" | python3 -c '
import json, sys
data=json.load(sys.stdin)
names=[]
def walk(x):
    if isinstance(x, dict):
        if isinstance(x.get("name"), str):
            names.append(x["name"])
        for v in x.values():
            walk(v)
    elif isinstance(x, list):
        for v in x:
            walk(v)
walk(data)
for name in names:
    lowered=name.lower().replace("_", "-")
    if lowered.endswith(".mcp.call-tool") or lowered.endswith(".mcp.calltool"):
        print(name)
        break
')"

if [[ -z "$call_tool_name" ]]; then
  echo "MCP callTool operation was not listed." >&2
  printf '%s\n' "$tools_json" >&2
  exit 1
fi

curl -fsS -X POST \
  -H 'Content-Type: application/json' \
  -d "{\"jsonrpc\":\"2.0\",\"id\":\"status\",\"method\":\"tools/call\",\"params\":{\"name\":\"$call_tool_name\",\"arguments\":{\"name\":\"sie.status\",\"arguments\":\"{\\\"detail\\\":\\\"summary\\\"}\"}}}" \
  "$BASE_URL/mcp" | grep 'knowledgeSpaceState' >/dev/null

curl -fsS -X POST \
  -H 'Content-Type: application/json' \
  -d "{\"jsonrpc\":\"2.0\",\"id\":\"query\",\"method\":\"tools/call\",\"params\":{\"name\":\"$call_tool_name\",\"arguments\":{\"name\":\"sie.query\",\"arguments\":\"{\\\"text\\\":\\\"KnowledgeSpace\\\",\\\"includeKnowledgeFrame\\\":true,\\\"registerKnowledgeSpace\\\":true}\"}}}" \
  "$BASE_URL/mcp" | grep 'knowledgeFrameId' >/dev/null

echo "KI10_SMOKE_OK"
