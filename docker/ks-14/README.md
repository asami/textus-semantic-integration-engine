# KS-14 SIE Validation Bundle

KS-14 verifies the Textus Semantic Integration Engine with in-memory providers,
external Fuseki/Chroma-compatible stores, and the packaged CAR runtime path.
Run every command below from the repository root.

## Public MCP Contract

CNCF exposes these seven read-only tools through JSON-RPC `POST /mcp`:

- `SemanticIntegrationEngine.SemanticRetrieval.query`
- `SemanticIntegrationEngine.SemanticRetrieval.explain`
- `SemanticIntegrationEngine.SemanticRetrieval.status`
- `SemanticIntegrationEngine.SemanticRetrieval.searchTerms`
- `SemanticIntegrationEngine.SemanticRetrieval.explainTerm`
- `SemanticIntegrationEngine.SemanticRetrieval.searchComponentReferences`
- `SemanticIntegrationEngine.SemanticRetrieval.getComponentReference`

Knowledge ingestion, provider administration, rebuild, HtmlIndexer, and the
legacy `Mcp.callTool` facade are not public MCP tools. SIE returns CAR/SAR
existence references only; `textus-cbd-support` owns detailed reuse guidance.

## Prerequisites

Local in-memory mode requires:

- Java 21
- sbt 1.9.7-compatible launcher
- Python 3, `curl`, and `lsof`

Stores-only and packaged-CAR modes additionally require:

- Docker Engine with the `docker compose` command
- network access on first use for Docker images and unresolved build artifacts

Packaged-CAR mode also requires Ruby with standard YAML support for project
metadata lookup.

Default host ports must be available for the selected mode:

| Port | Owner |
|------|-------|
| `8081` | Chroma-compatible `sie-embedding` adapter |
| `9030` | Fuseki dataset `/ds` |
| `19532` | local CNCF server |
| `19533` | degraded-provider smoke CNCF server |
| `19536` | packaged-CAR CNCF server |

Lifecycle scripts refuse to reuse an unowned CNCF server or KS-14 CNCF
container. Use `CNCF_SERVER_PORT` for local modes and
`TEXTUS_SIE_CNCF_PORT` for packaged mode when their defaults are occupied.

## Verification Modes

### Local In-Memory

```sh
scripts/demo/run-local-mcp-demo.sh
```

This external-service-free path starts an owned local CNCF process with
in-memory RDF and Vector providers. It ingests the shared BoK fixture and checks
the complete typed MCP contract, terminology result classes, and CAR/SAR
existence references.

Expected final output:

```text
SIE_BOK_FIXTURE_PROBE_OK
SIE_MCP_DEMO_OK
```

The script removes its server and temporary runtime directory.

### Stores-Only

```sh
docker/ks-14/scripts/run-ki10-smoke.sh
```

This path starts Fuseki and `sie-embedding` in Docker, imports deterministic
seed data, and starts an owned CNCF process on the host with:

- `TEXTUS_SIE_RDF_DB=fuseki`
- `TEXTUS_SIE_VECTOR_DB=chroma`
- `TEXTUS_SIE_FUSEKI_ENDPOINT=http://127.0.0.1:9030`
- `TEXTUS_SIE_CHROMA_ENDPOINT=http://127.0.0.1:8081`

The reference adapter and SIE runtime use the same embedding contract:

- protocol `textus.sie.embedding.v1`;
- model `deterministic-sha256-v1`;
- 128 dimensions;
- request batch size 128;
- embedding timeout 30 seconds.

Adapter-side `SIE_EMBEDDING_MAXIMUM_BATCH_SIZE` and
`SIE_EMBEDDING_MAXIMUM_TIMEOUT_SECONDS` are admission maxima. SIE sends its
effective `TEXTUS_SIE_EMBEDDING_*` values with every Vector query, index,
dataset replacement, and rebuild request. Identity mismatch or an execution
value above the adapter maximum is rejected before embedding work.

The adapter persists protocol, model, and dimensions in Chroma collection
metadata. A pre-existing collection with missing or different identity is not
reused: heartbeat and data operations fail with an incompatibility response.
Remove and rebuild that owned KS-14 collection, or run an explicit migration,
before changing the embedding model or dimensions.

The smoke verifies paper information import, InformationSpace and KnowledgeSpace
state, provider-backed query, typed MCP BoK retrieval, and the boundary between
default metadata-only ingestion and explicit `KnowledgeStoreAdmin.indexHtmlSite`.

Expected final markers:

```text
SIE_BOK_FIXTURE_PROBE_OK
SIE_HTML_INDEX_BOUNDARY_OK
KI10_SMOKE_OK
```

The owned CNCF process and probe datasets are removed. Fuseki and
`sie-embedding` remain running for subsequent provider tests.

### Generic Federation Contract

```sh
export COZY_RUNTIME_DEV_DIR=/absolute/path/to/cozy
docker/ks-14/scripts/run-generic-federation-smoke.sh
```

This focused path starts and checks the stores, then runs the generated
`KnowledgeFederation` ActionCall contract against Fuseki and the
Chroma-compatible adapter. It verifies replacement, fresh-runtime inspection,
query, RDF explanation, status, rebuild retention, and removal for a non-BoK
dataset. Success prints:

```text
SIE_GENERIC_FEDERATION_PROVIDER_OK
```

The dedicated ScalaTest suite is canceled during normal test discovery when
`TEXTUS_SIE_PROVIDER_BACKED_TEST` is not enabled, so the ordinary unit-test path
does not require Docker. Until the declared Cozy `0.3.0-SNAPSHOT` artifact route
is repaired, `COZY_RUNTIME_DEV_DIR` is a required explicit source-runtime
dependency and the runner fails before starting stores when it is absent.

### Packaged CAR Full Stack

```sh
docker/ks-14/scripts/run-packaged-car-mcp-demo.sh
```

This path builds the current CAR, publishes the exact project version to the
selected local warehouse, and verifies byte equality between the project and
warehouse archives. It then starts Dockerized Textus with the project-resolved
CNCF runtime classpath (currently `0.5.1-SNAPSHOT`) and loads the packaged CAR
by exact selector.

The lifecycle automatically combines `docker-compose.yml` with
`docker-compose.packaged.yml`. In this packaged-only topology, CNCF, Fuseki,
the seed task, and `sie-embedding` share the CNCF network namespace. The
mounted `.textus/config.yaml` is therefore the provider configuration source and
uses these literal loopback endpoints:

- `textus.sie.fuseki.endpoint=http://127.0.0.1:3030`
- `textus.sie.chroma.endpoint=http://127.0.0.1:8081`

This is a development sidecar boundary, not a relaxation of the deployment
security policy: a provider outside the shared namespace must use HTTPS. The
`textus` Docker launcher does not forward arbitrary `--textus.sie.*` arguments
to the CAR runtime, so the mounted CNCF configuration is intentionally the
single source for these values.

The lifecycle checks canonical Help, Manual, OpenAPI, JSON-RPC MCP discovery,
and the same BoK fixture outcomes as local mode.

Expected final markers:

```text
SIE_PACKAGED_CAR_ROUTES_OK
SIE_BOK_FIXTURE_PROBE_OK
SIE_PACKAGED_CAR_MCP_OK
```

The default local warehouse is `~/.cncf/local`; override it with
`TEXTUS_SIE_WAREHOUSE`. The lifecycle removes its CNCF container, temporary
runtime bundle, and fixture datasets while leaving the reusable store
containers running.

### Provider Migration Dry Run

```sh
scripts/phase5/run-provider-migration-dry-run.sh
```

This P5-43 lifecycle starts an owned local SIE server on port `19537` and calls
public `KnowledgeStoreAdmin` initialization routes against a dedicated dry-run
dataset and staged collection. It verifies the resulting provider inventories,
then removes only the dry-run state. The legacy default graph and
`simplemodeling` collection are not touched. The complete procedure is in
[`docs/spec/provider-operator-migration.md`](../../docs/spec/provider-operator-migration.md).

## Store Maintenance

Start or check the external stores independently:

```sh
docker/ks-14/scripts/start-stores.sh
docker/ks-14/scripts/check-stores.sh
docker/ks-14/scripts/import-vector-provider.sh
```

`check-stores.sh` verifies the Fuseki dataset, a SPARQL query, and the embedding
adapter heartbeat. Success prints:

```text
KS-14 stores are reachable.
```

`init-fuseki` loads `seed/site.jsonld` and `seed/ontology.ttl` only when the
dataset is empty. Vector seed data is loaded through the adapter API rather than
by modifying Chroma files.

The adapter exposes source-owned dataset lifecycle endpoints used by SIE:

- `POST /api/v1/collections/{collection}/datasets/replace`
- `POST /api/v1/collections/{collection}/datasets/remove`
- `POST /api/v1/collections/{collection}/datasets/inspect`

Replacement removes stale records for the same `datasetId` before publishing
the new generation. Removal deletes every record owned by that dataset.

## Provider Diagnostics

Inspect container state and recent logs:

```sh
docker compose -f docker/ks-14/docker-compose.yml ps --all
docker compose -f docker/ks-14/docker-compose.yml logs --no-color --tail=120 fuseki sie-embedding cncf
```

Check store reachability before diagnosing SIE:

```sh
docker/ks-14/scripts/check-stores.sh
```

When CNCF is running on port `19532`, inspect the typed runtime status directly:

```sh
curl -fsS -X POST \
  -H 'Content-Type: application/json' \
  --data '{"jsonrpc":"2.0","id":"status","method":"tools/call","params":{"name":"SemanticIntegrationEngine.SemanticRetrieval.status","arguments":{"detail":"summary"}}}' \
  http://127.0.0.1:19532/mcp
```

A provider failure is represented by `overall=degraded` and provider-specific
detail such as `rdf=fuseki:unavailable` or `vector=chroma:unavailable`. One
unavailable provider must not terminate the complete CNCF runtime.

The dedicated degraded-path smoke leaves Chroma ready, points Fuseki at a known
unreachable loopback endpoint, calls the typed status tool twice, and confirms
that OpenAPI remains responsive:

```sh
docker/ks-14/scripts/run-provider-degraded-smoke.sh
```

Expected final output:

```text
SIE_PROVIDER_DEGRADED_OK
KS14_PROVIDER_DEGRADED_OK
```

Common failures:

- `already responding` or `already in use`: another process owns the selected
  CNCF port; choose another port or stop that process explicitly.
- `refusing to reuse or replace unowned state`: a KS-14 CNCF container already
  exists; inspect it before removing it.
- `stores are reachable` is absent: inspect Fuseki and `sie-embedding` logs and
  confirm ports `9030` and `8081` are available.
- `overall=degraded`: inspect the `detail` field to identify the unavailable
  RDF or Vector provider and verify its configured endpoint.
- a lifecycle success marker is absent: treat the run as failed even if an
  earlier HTTP request succeeded; inspect the owned server log or Docker logs.

Stores-only smoke logs are written under `docker/ks-14/.runtime` while the
process is active. Packaged-server logs are available through
`docker compose logs cncf`. Lifecycle cleanup removes only state it owns; it
does not stop or overwrite an unrelated process, container, or provider
dataset.
