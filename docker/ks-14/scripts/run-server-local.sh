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
export TEXTUS_SIE_EMBEDDING_PROTOCOL_VERSION="${TEXTUS_SIE_EMBEDDING_PROTOCOL_VERSION:-textus.sie.embedding.v1}"
export TEXTUS_SIE_EMBEDDING_MODEL="${TEXTUS_SIE_EMBEDDING_MODEL:-deterministic-sha256-v1}"
export TEXTUS_SIE_EMBEDDING_DIMENSIONS="${TEXTUS_SIE_EMBEDDING_DIMENSIONS:-128}"
export TEXTUS_SIE_EMBEDDING_REQUEST_BATCH_SIZE="${TEXTUS_SIE_EMBEDDING_REQUEST_BATCH_SIZE:-128}"
export TEXTUS_SIE_EMBEDDING_TIMEOUT_SECONDS="${TEXTUS_SIE_EMBEDDING_TIMEOUT_SECONDS:-30}"
export CNCF_SERVER_PORT="${CNCF_SERVER_PORT:-18005}"
export CNCF_HTTP_BASEURL="${CNCF_HTTP_BASEURL:-http://127.0.0.1:$CNCF_SERVER_PORT}"

runtime_config_args=(
  "--textus.resource.url.file.roots=$PROJECT_ROOT/demo/knowledge-source"
  "--textus.sie.rdf-db=$TEXTUS_SIE_RDF_DB"
  "--textus.sie.vector-db=$TEXTUS_SIE_VECTOR_DB"
  "--textus.sie.fuseki.endpoint=$TEXTUS_SIE_FUSEKI_ENDPOINT"
  "--textus.sie.fuseki.dataset=$TEXTUS_SIE_FUSEKI_DATASET"
  "--textus.sie.chroma.endpoint=$TEXTUS_SIE_CHROMA_ENDPOINT"
  "--textus.sie.chroma.collection=$TEXTUS_SIE_CHROMA_COLLECTION"
  "--textus.sie.provider.timeout-seconds=$TEXTUS_SIE_PROVIDER_TIMEOUT_SECONDS"
  "--textus.sie.embedding.protocol-version=$TEXTUS_SIE_EMBEDDING_PROTOCOL_VERSION"
  "--textus.sie.embedding.model=$TEXTUS_SIE_EMBEDDING_MODEL"
  "--textus.sie.embedding.dimensions=$TEXTUS_SIE_EMBEDDING_DIMENSIONS"
  "--textus.sie.embedding.request-batch-size=$TEXTUS_SIE_EMBEDDING_REQUEST_BATCH_SIZE"
  "--textus.sie.embedding.timeout-seconds=$TEXTUS_SIE_EMBEDDING_TIMEOUT_SECONDS"
)

if [[ "${TEXTUS_SIE_SKIP_RUNTIME_CLASSPATH_UPDATE:-false}" != "true" ]]; then
  "$PROJECT_ROOT/scripts/update-runtime-classpath.sh"
fi

exec "$PROJECT_ROOT/scripts/run-server.sh" "${runtime_config_args[@]}" "$@"
