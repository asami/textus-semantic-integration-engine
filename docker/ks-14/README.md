# KS-14 Docker Validation Bundle

This bundle starts only the external stores used by the KS-14 live validation.
The CNCF / `textus-sie` component itself stays on the local JVM.

Services:

- Fuseki: `http://127.0.0.1:9030/ds`
- `sie-embedding` Chroma adapter: `http://127.0.0.1:8081`

## Start Stores

```sh
docker/ks-14/scripts/start-stores.sh
docker/ks-14/scripts/check-stores.sh
```

`init-fuseki` loads `seed/site.jsonld` and `seed/ontology.ttl` into Fuseki if
the dataset is empty. Vector data is loaded through the adapter API:

```sh
docker/ks-14/scripts/import-vector-provider.sh
```

## Start Local CNCF / textus-sie

```sh
docker/ks-14/scripts/run-server-local.sh
```

The script sets the SIE provider environment to:

- `TEXTUS_SIE_RDF_DB=fuseki`
- `TEXTUS_SIE_VECTOR_DB=chroma`
- `TEXTUS_SIE_FUSEKI_ENDPOINT=http://127.0.0.1:9030`
- `TEXTUS_SIE_CHROMA_ENDPOINT=http://127.0.0.1:8081`

Use CNCF client operations or MCP to verify `status`, `query`, and `explain`.
