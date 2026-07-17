#!/bin/sh
set -eu

echo "[ks14:init-fuseki] waiting for Fuseki"
until curl -fsS http://127.0.0.1:3030/ >/dev/null 2>&1; do
  sleep 2
done

echo "[ks14:init-fuseki] waiting for dataset /ds"
until curl -fsS http://127.0.0.1:3030/ds >/dev/null 2>&1; do
  sleep 2
done

COUNT="$(curl -fsS http://127.0.0.1:3030/ds/query \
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
  http://127.0.0.1:3030/ds/data >/dev/null

echo "[ks14:init-fuseki] loading seed ontology TTL"
curl -fsS -X POST \
  -H "Content-Type: text/turtle" \
  --data-binary @/seed/ontology.ttl \
  http://127.0.0.1:3030/ds/data >/dev/null

echo "[ks14:init-fuseki] completed"
