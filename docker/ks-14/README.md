# KS-14 Docker Validation Bundle

This bundle supports two validation modes:

- Stores-only mode starts Fuseki and the `sie-embedding` Chroma adapter, while
  CNCF / `textus-sie` stays on the local JVM.
- Full-stack mode also starts CNCF inside Docker through the `textus` launcher
  and resolves `textus-semantic-integration-engine.car` from the configured
  component repository.

Services:

- Fuseki: `http://127.0.0.1:9030/ds`
- `sie-embedding` Chroma adapter: `http://127.0.0.1:8081`
- CNCF through `textus`: `http://127.0.0.1:19532`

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

The adapter also owns source-scoped component dataset lifecycle endpoints used
by BoK ingestion:

- `POST /api/v1/collections/{collection}/datasets/replace`
- `POST /api/v1/collections/{collection}/datasets/remove`

Replacement deletes stale chunks for the same `datasetId` before indexing the
current component documents. Removal deletes every chunk owned by that
`datasetId`.

## Start Local CNCF / textus-sie

```sh
docker/ks-14/scripts/run-server-local.sh
```

Local mode uses the CNCF developer launcher:

```sh
cncf dev server --project <textus-sie> --component-dev-dir <textus-sie>
```

The script sets the SIE provider environment to:

- `TEXTUS_SIE_RDF_DB=fuseki`
- `TEXTUS_SIE_VECTOR_DB=chroma`
- `TEXTUS_SIE_FUSEKI_ENDPOINT=http://127.0.0.1:9030`
- `TEXTUS_SIE_CHROMA_ENDPOINT=http://127.0.0.1:8081`

Use CNCF client operations or MCP to verify `status`, `query`, and `explain`.

## Run Phase 26 Paper Flow Smoke

The KI-10 smoke starts the stores, imports vector seed data, starts the local
CNCF server when needed, runs `InformationImport.runPaperFlow`, checks
InformationSpace and KnowledgeSpace admin pages, and verifies `/mcp` calls for
`sie.status` and `sie.query`:

```sh
docker/ks-14/scripts/run-ki10-smoke.sh
```

Expected final output:

```text
KI10_SMOKE_OK
```

## Start Full Stack

Full-stack mode is intended for CAR registration validation. It builds a small
runtime image with `textus` and `cncf` installed from the SimpleModeling
Coursier channel, then starts CNCF inside Docker.

```sh
docker/ks-14/scripts/start-full-stack.sh
docker/ks-14/scripts/check-stores.sh
docker/ks-14/scripts/check-cncf-server.sh
docker/ks-14/scripts/run-car-status.sh
docker/ks-14/scripts/run-car-query.sh "KnowledgeSpace"
```

Before the CAR is published to the public repository, the CNCF container reads
the local warehouse mounted at `/warehouse`. The host path defaults to
`/Users/asami/src/maven-repository`; override it when needed:

```sh
TEXTUS_SIE_WAREHOUSE=/path/to/warehouse docker/ks-14/scripts/start-full-stack.sh
```

After public CAR registration, the same config falls back to
`https://www.simplemodeling.org/repository/car`. The runtime image still uses
the standard runtime catalog and Maven repository from SimpleModeling.org.

The full-stack server uses the same provider settings as local mode, but points
to Docker service names inside the compose network:

- `TEXTUS_SIE_FUSEKI_ENDPOINT=http://fuseki:3030`
- `TEXTUS_SIE_CHROMA_ENDPOINT=http://sie-embedding:8081`

The Dockerized CNCF path is a deployment validation path. During active
component development, stores-only mode plus the local JVM server remains the
faster loop.
