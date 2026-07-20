#!/bin/sh
set -eu

FUSEKI_ENDPOINT="${FUSEKI_ENDPOINT:-http://fuseki:3030}"

echo "[ks14:init-fuseki] waiting for Fuseki"
until curl -fsS "$FUSEKI_ENDPOINT/" >/dev/null 2>&1; do
  sleep 2
done

echo "[ks14:init-fuseki] waiting for dataset /ds"
until curl -fsS "$FUSEKI_ENDPOINT/ds" >/dev/null 2>&1; do
  sleep 2
done

COUNT="$(curl -fsS "$FUSEKI_ENDPOINT/ds/query" \
  --data-urlencode 'query=SELECT (COUNT(*) AS ?c) WHERE { ?s ?p ?o }' \
  -H 'Accept: application/sparql-results+json' \
  | grep -o '"value"[[:space:]]*:[[:space:]]*"[0-9]*"' \
  | sed 's/.*"value"[[:space:]]*:[[:space:]]*"//;s/"//')"

if [ -n "$COUNT" ] && [ "$COUNT" != "0" ]; then
  echo "[ks14:init-fuseki] dataset already has $COUNT triples; skipping"
  exit 0
fi

echo "[ks14:init-fuseki] loading seed JSON-LD"
curl -fsS -X POST \
  -H "Content-Type: application/ld+json" \
  --data-binary @/seed/site.jsonld \
  "$FUSEKI_ENDPOINT/ds/data" >/dev/null

echo "[ks14:init-fuseki] loading seed ontology TTL"
curl -fsS -X POST \
  -H "Content-Type: text/turtle" \
  --data-binary @/seed/ontology.ttl \
  "$FUSEKI_ENDPOINT/ds/data" >/dev/null

echo "[ks14:init-fuseki] completed"
