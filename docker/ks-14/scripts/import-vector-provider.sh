#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
KS14_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
ENDPOINT="${TEXTUS_SIE_CHROMA_ENDPOINT:-http://127.0.0.1:8081}"
COLLECTION="${TEXTUS_SIE_CHROMA_COLLECTION:-simplemodeling}"
SOURCE_ID="${TEXTUS_SIE_SOURCE_ID:-simplemodeling-site}"

CONTENT="$(tr '\n' ' ' < "$KS14_DIR/seed/site.jsonld")"

curl -fsS -X POST \
  -H "Content-Type: application/json" \
  -d "{\"sourceId\":\"$SOURCE_ID\",\"title\":\"KS-14 seed\",\"uri\":\"file://ks-14/seed/site.jsonld\",\"content\":$(printf '%s' "$CONTENT" | python3 -c 'import json,sys; print(json.dumps(sys.stdin.read()))'),\"mediaType\":\"application/ld+json\",\"metadata\":\"ks14=seed\"}" \
  "$ENDPOINT/api/v1/collections/$COLLECTION/sources" >/dev/null

curl -fsS -X POST \
  -H "Content-Type: application/json" \
  -d "{\"sourceId\":\"$SOURCE_ID\",\"documentId\":\"$SOURCE_ID\",\"title\":\"KS-14 seed\",\"uri\":\"file://ks-14/seed/site.jsonld\",\"chunkSize\":800,\"overlap\":80,\"metadata\":\"ks14=seed\"}" \
  "$ENDPOINT/api/v1/collections/$COLLECTION/documents" >/dev/null

echo "KS-14 vector seed imported."
