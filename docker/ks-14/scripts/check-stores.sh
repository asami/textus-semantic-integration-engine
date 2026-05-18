#!/usr/bin/env bash
set -euo pipefail

curl -fsS http://127.0.0.1:9030/ds >/dev/null
curl -fsS -H 'Accept: application/sparql-results+json' \
  --data-urlencode 'query=SELECT * WHERE { ?s ?p ?o } LIMIT 1' \
  http://127.0.0.1:9030/ds/query >/dev/null
curl -fsS http://127.0.0.1:8081/api/v1/heartbeat >/dev/null

echo "KS-14 stores are reachable."
