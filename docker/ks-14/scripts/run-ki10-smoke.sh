#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
KS14_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
BOK_ROOT="${TEXTUS_BOK_ROOT:-$(cd "$PROJECT_ROOT/.." && pwd)/textus-bok}"
BOK_SAR_RUNNER="$BOK_ROOT/scripts/run-bok-codex-sar.sh"
BASE_URL="${CNCF_HTTP_BASEURL:-http://127.0.0.1:${CNCF_SERVER_PORT:-18005}}"
CHROMA_COLLECTION="${TEXTUS_SIE_CHROMA_COLLECTION:-simplemodeling}"
export TEXTUS_SIE_EMBEDDING_PROTOCOL_VERSION="${TEXTUS_SIE_EMBEDDING_PROTOCOL_VERSION:-textus.sie.embedding.v1}"
export TEXTUS_SIE_EMBEDDING_MODEL="${TEXTUS_SIE_EMBEDDING_MODEL:-deterministic-sha256-v1}"
export TEXTUS_SIE_EMBEDDING_DIMENSIONS="${TEXTUS_SIE_EMBEDDING_DIMENSIONS:-128}"
export TEXTUS_SIE_EMBEDDING_REQUEST_BATCH_SIZE="${TEXTUS_SIE_EMBEDDING_REQUEST_BATCH_SIZE:-128}"
export TEXTUS_SIE_EMBEDDING_TIMEOUT_SECONDS="${TEXTUS_SIE_EMBEDDING_TIMEOUT_SECONDS:-30}"
RUNTIME_DIR="$KS14_DIR/.runtime"
SAR_RUNTIME_DIR="$RUNTIME_DIR/bok-sar"
SAR_LAUNCH_LABEL="${TEXTUS_BOK_KS14_LAUNCH_LABEL:-org.textus.bok-ks14-smoke}"
sar_started="false"

mkdir -p "$RUNTIME_DIR"

run_bok_sar() {
  env \
    TEXTUS_SIE_ROOT="$PROJECT_ROOT" \
    TEXTUS_BOK_CODEX_RUN_DIR="$SAR_RUNTIME_DIR" \
    TEXTUS_BOK_CODEX_LAUNCH_LABEL="$SAR_LAUNCH_LABEL" \
    TEXTUS_BOK_CODEX_SKIP_BUILD="${TEXTUS_SIE_SKIP_CAR_BUILD:-false}" \
    CNCF_SERVER_PORT="${CNCF_SERVER_PORT:-18005}" \
    CNCF_HTTP_BASEURL="$BASE_URL" \
    TEXTUS_SIE_RDF_DB=fuseki \
    TEXTUS_SIE_VECTOR_DB=chroma \
    TEXTUS_SIE_FUSEKI_ENDPOINT="${TEXTUS_SIE_FUSEKI_ENDPOINT:-http://127.0.0.1:9030}" \
    TEXTUS_SIE_FUSEKI_DATASET="${TEXTUS_SIE_FUSEKI_DATASET:-ds}" \
    TEXTUS_SIE_CHROMA_ENDPOINT="${TEXTUS_SIE_CHROMA_ENDPOINT:-http://127.0.0.1:8081}" \
    TEXTUS_SIE_CHROMA_COLLECTION="$CHROMA_COLLECTION" \
    TEXTUS_SIE_PROVIDER_TIMEOUT_SECONDS="${TEXTUS_SIE_PROVIDER_TIMEOUT_SECONDS:-10}" \
    TEXTUS_SIE_EMBEDDING_PROTOCOL_VERSION="$TEXTUS_SIE_EMBEDDING_PROTOCOL_VERSION" \
    TEXTUS_SIE_EMBEDDING_MODEL="$TEXTUS_SIE_EMBEDDING_MODEL" \
    TEXTUS_SIE_EMBEDDING_DIMENSIONS="$TEXTUS_SIE_EMBEDDING_DIMENSIONS" \
    TEXTUS_SIE_EMBEDDING_REQUEST_BATCH_SIZE="$TEXTUS_SIE_EMBEDDING_REQUEST_BATCH_SIZE" \
    TEXTUS_SIE_EMBEDDING_TIMEOUT_SECONDS="$TEXTUS_SIE_EMBEDDING_TIMEOUT_SECONDS" \
    "$BOK_SAR_RUNNER" "$1"
}

cleanup() {
  if [[ "$sar_started" == "true" ]]; then
    run_bok_sar stop >/dev/null 2>&1 || true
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
wait_for_http "http://127.0.0.1:9030/ds" "Fuseki"
wait_for_http "http://127.0.0.1:8081/api/v1/heartbeat" "Chroma-compatible embedding store"
"$SCRIPT_DIR/check-stores.sh"
"$SCRIPT_DIR/import-vector-provider.sh"

if [[ ! -x "$BOK_SAR_RUNNER" ]]; then
  echo "Textus BoK SAR runner is missing: $BOK_SAR_RUNNER" >&2
  exit 1
fi

if curl -fsS "$BASE_URL/web" >/dev/null 2>&1; then
  echo "A server is already responding at $BASE_URL; refusing to reuse an unowned process." >&2
  exit 1
fi

sar_started="true"
run_bok_sar start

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

"$BOK_ROOT/scripts/probe-bok-codex-sar.py" \
  --base-url "$BASE_URL" \
  --source-uri "$(cd "$BOK_ROOT/examples/bok-codex-sar/fixtures" && pwd -P | sed 's#^#file://#')/" \
  --expected-rdf-provider fuseki \
  --expected-vector-provider chroma
"$PROJECT_ROOT/scripts/demo/probe-html-index-boundary.py" \
  --base-url "$BASE_URL" \
  --chroma-url "http://127.0.0.1:8081" \
  --collection "$CHROMA_COLLECTION" \
  --fuseki-url "http://127.0.0.1:9030/ds" \
  --metadata-source "$BOK_ROOT/examples/bok-codex-sar/fixtures"

echo "KI10_SMOKE_OK"
