#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
KS14_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
ENDPOINT="${TEXTUS_SIE_CHROMA_ENDPOINT:-http://127.0.0.1:8081}"
COLLECTION="${TEXTUS_SIE_CHROMA_COLLECTION:-simplemodeling}"
SOURCE_ID="${TEXTUS_SIE_SOURCE_ID:-simplemodeling-site}"
EMBEDDING_PROTOCOL_VERSION="${TEXTUS_SIE_EMBEDDING_PROTOCOL_VERSION:-textus.sie.embedding.v1}"
EMBEDDING_MODEL="${TEXTUS_SIE_EMBEDDING_MODEL:-deterministic-sha256-v1}"
EMBEDDING_DIMENSIONS="${TEXTUS_SIE_EMBEDDING_DIMENSIONS:-128}"
EMBEDDING_REQUEST_BATCH_SIZE="${TEXTUS_SIE_EMBEDDING_REQUEST_BATCH_SIZE:-128}"
EMBEDDING_TIMEOUT_SECONDS="${TEXTUS_SIE_EMBEDDING_TIMEOUT_SECONDS:-30}"
export EMBEDDING_PROTOCOL_VERSION EMBEDDING_MODEL EMBEDDING_DIMENSIONS
export EMBEDDING_REQUEST_BATCH_SIZE EMBEDDING_TIMEOUT_SECONDS

CONTENT="$(tr '\n' ' ' < "$KS14_DIR/seed/site.jsonld")"
EMBEDDING="$(python3 -c '
import json
import os
print(json.dumps({
    "protocolVersion": os.environ["EMBEDDING_PROTOCOL_VERSION"],
    "model": os.environ["EMBEDDING_MODEL"],
    "dimensions": int(os.environ["EMBEDDING_DIMENSIONS"]),
    "requestBatchSize": int(os.environ["EMBEDDING_REQUEST_BATCH_SIZE"]),
    "timeoutSeconds": int(os.environ["EMBEDDING_TIMEOUT_SECONDS"]),
}, separators=(",", ":")))
')"

curl -fsS -X POST \
  -H "Content-Type: application/json" \
  -d "{\"sourceId\":\"$SOURCE_ID\",\"title\":\"KS-14 seed\",\"uri\":\"file://ks-14/seed/site.jsonld\",\"content\":$(printf '%s' "$CONTENT" | python3 -c 'import json,sys; print(json.dumps(sys.stdin.read()))'),\"mediaType\":\"application/ld+json\",\"metadata\":\"ks14=seed\"}" \
  "$ENDPOINT/api/v1/collections/$COLLECTION/sources" >/dev/null

curl -fsS -X POST \
  -H "Content-Type: application/json" \
  -d "{\"sourceId\":\"$SOURCE_ID\",\"documentId\":\"$SOURCE_ID\",\"title\":\"KS-14 seed\",\"uri\":\"file://ks-14/seed/site.jsonld\",\"chunkSize\":800,\"overlap\":80,\"metadata\":\"ks14=seed\",\"embedding\":$EMBEDDING}" \
  "$ENDPOINT/api/v1/collections/$COLLECTION/documents" >/dev/null

echo "KS-14 vector seed imported."
