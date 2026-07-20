#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"

if [[ -z "${COZY_RUNTIME_DEV_DIR:-}" ]]; then
  echo "COZY_RUNTIME_DEV_DIR must identify the compatible Cozy source runtime." >&2
  exit 2
fi

"$SCRIPT_DIR/start-stores.sh"
"$SCRIPT_DIR/check-stores.sh"

cd "$PROJECT_ROOT"
TEXTUS_SIE_PROVIDER_BACKED_TEST=true \
TEXTUS_SIE_FUSEKI_ENDPOINT="${TEXTUS_SIE_FUSEKI_ENDPOINT:-http://127.0.0.1:9030}" \
TEXTUS_SIE_FUSEKI_DATASET="${TEXTUS_SIE_FUSEKI_DATASET:-ds}" \
TEXTUS_SIE_CHROMA_ENDPOINT="${TEXTUS_SIE_CHROMA_ENDPOINT:-http://127.0.0.1:8081}" \
TEXTUS_SIE_CHROMA_COLLECTION="${TEXTUS_SIE_CHROMA_COLLECTION:-phase6-federation}" \
sbt --batch "testOnly org.simplemodeling.textus.semanticintegration.KnowledgeFederationProviderBackedSpec"

echo "SIE_GENERIC_FEDERATION_PROVIDER_OK"
