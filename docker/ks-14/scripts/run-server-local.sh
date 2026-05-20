#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"

export TEXTUS_SIE_RDF_DB="${TEXTUS_SIE_RDF_DB:-fuseki}"
export TEXTUS_SIE_VECTOR_DB="${TEXTUS_SIE_VECTOR_DB:-chroma}"
export TEXTUS_SIE_FUSEKI_ENDPOINT="${TEXTUS_SIE_FUSEKI_ENDPOINT:-http://127.0.0.1:9030}"
export TEXTUS_SIE_FUSEKI_DATASET="${TEXTUS_SIE_FUSEKI_DATASET:-ds}"
export TEXTUS_SIE_CHROMA_ENDPOINT="${TEXTUS_SIE_CHROMA_ENDPOINT:-http://127.0.0.1:8081}"
export TEXTUS_SIE_CHROMA_COLLECTION="${TEXTUS_SIE_CHROMA_COLLECTION:-simplemodeling}"
export TEXTUS_SIE_PROVIDER_TIMEOUT_SECONDS="${TEXTUS_SIE_PROVIDER_TIMEOUT_SECONDS:-10}"
CNCF_RUNTIME_DEV_DIR="${CNCF_RUNTIME_DEV_DIR:-/Users/asami/src/dev2025/cloud-native-component-framework}"
CNCF_SERVER_PORT="${CNCF_SERVER_PORT:-19532}"
CNCF_HTTP_BASEURL="${CNCF_HTTP_BASEURL:-http://127.0.0.1:$CNCF_SERVER_PORT}"
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Dcncf.server.port=$CNCF_SERVER_PORT -Dcncf.http.baseurl=$CNCF_HTTP_BASEURL"

cncf dev classpath --project "$PROJECT_ROOT"

exec cncf dev server \
  --project "$PROJECT_ROOT" \
  --runtime-dev-dir "$CNCF_RUNTIME_DEV_DIR" \
  --port "$CNCF_SERVER_PORT" \
  --project-activation none \
  --component-dev-dir "$PROJECT_ROOT" \
  --no-default-components \
  --component-factory-class org.simplemodeling.textus.semanticintegration.impl.ComponentFactory
