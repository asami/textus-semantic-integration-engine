# KS-14 SIE Validation Bundle

KS-14 verifies the Textus Semantic Integration Engine with in-memory providers,
external Fuseki/Chroma-compatible stores, and the packaged CAR runtime path.
Run every command below from the repository root.

## Public MCP Contract

CNCF exposes these seven read-only tools through the operational BoK SAR's
JSON-RPC `POST /mcp`:

- `org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.query`
- `org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.explain`
- `org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.status`
- `Bok.BokRetrieval.searchTerms`
- `Bok.BokRetrieval.explainTerm`
- `Bok.BokRetrieval.searchComponentReferences`
- `Bok.BokRetrieval.getComponentReference`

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
| `18006` | local or packaged CNCF server (SIE standard port) |
| `19533` | degraded-provider smoke CNCF server |

Lifecycle scripts refuse to reuse an unowned CNCF server or KS-14 CNCF
container. Use `CNCF_SERVER_PORT` for local modes and
`TEXTUS_SIE_CNCF_PORT` for packaged mode when their defaults are occupied.

## Verification Modes

### Local In-Memory

```sh
scripts/demo/run-local-mcp-demo.sh
```

This external-service-free path starts the Textus BoK operational SAR with
in-memory RDF and Vector providers. It replaces the shared BoK fixture and
checks the BoK-owned typed MCP contract and the absence of transitional SIE BoK
tools.

Expected final output:

```text
BOK_CODEX_SAR_OK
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
state, provider-backed query, BoK-owned typed MCP retrieval, and the boundary
between Textus BoK metadata-only replacement and explicit
`KnowledgeStoreAdmin.indexHtmlSite`.

Expected final markers:

```text
BOK_CODEX_SAR_OK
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
does not require Docker. Until the declared Cozy `0.3.3-SNAPSHOT` artifact route
is repaired, `COZY_RUNTIME_DEV_DIR` is a required explicit source-runtime
dependency and the runner fails before starting stores when it is absent.

### Packaged CAR Full Stack

```sh
docker/ks-14/scripts/run-packaged-car-mcp-demo.sh
```

This path builds the SIE, BoK, and scraper CARs, publishes their exact project
versions to the selected local warehouse, and verifies byte equality between
each project and warehouse archive. It packages the BoK-owned subsystem
descriptor as a SAR, then starts Dockerized CNCF with the project-resolved
CNCF runtime classpath (currently `0.5.3-SNAPSHOT`) and loads that SAR through
the CNCF launcher.

The lifecycle automatically combines `docker-compose.yml` with
`docker-compose.packaged.yml`. In this packaged-only topology, CNCF, Fuseki,
the seed task, and `sie-embedding` share the CNCF network namespace. The
mounted `.textus/config.yaml` is therefore the provider configuration source and
uses these literal loopback endpoints:

- `textus.sie.fuseki.endpoint=http://127.0.0.1:3030`
- `textus.sie.chroma.endpoint=http://127.0.0.1:8081`

The mounted `.textus/config.yaml` also sets `textus.server.host=0.0.0.0` for
the Docker container listener; this wildcard is required for Docker's
published local port to reach CNCF. It applies only to this mounted Docker
configuration, while CNCF's non-container default remains loopback
(`127.0.0.1`).

This is a development sidecar boundary, not a relaxation of the deployment
security policy: a provider outside the shared namespace must use HTTPS. The
mounted CNCF configuration is intentionally the single source for these
provider values.

The lifecycle checks canonical Help, Manual, OpenAPI, JSON-RPC MCP discovery,
and the same BoK-owned typed replacement and retrieval outcomes as local mode.

Expected final markers:

```text
SIE_PACKAGED_CAR_ROUTES_OK
BOK_CODEX_SAR_OK
SIE_PACKAGED_CAR_MCP_OK
```

The default local warehouse is `~/.cncf/local`; override it with
`TEXTUS_SIE_WAREHOUSE`. The lifecycle removes its CNCF container, temporary
runtime bundle, and fixture datasets while leaving the reusable store
containers running.

#### Prebuilt Packaged-Only Admission

Use the following explicit-input mode only with artifacts created in a
task-private local recursive-publish warehouse and its matching prebuilt
runtime bundle. It is a Phase 61.5.1 admission check, not a release,
publication, or fallback path.

```sh
export TEXTUS_SIE_PREBUILT_WAREHOUSE=/absolute/path/to/task-private-warehouse
export TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE=/absolute/path/to/prebuilt-runtime-bundle
export TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE=/absolute/path/to/sealed-launcher-closure
export TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE_SHA256=<sha256-of-sealed-launcher-json>
export TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE=/absolute/path/to/component-dependency-cache
export TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE_SHA256=<sha256-of-component-dependency-cache-json>
export TEXTUS_SIE_PREBUILT_SIE_CAR_SHA256=<sha256-of-sie-car>
export TEXTUS_SIE_PREBUILT_SCRAPER_CAR_SHA256=<sha256-of-scraper-car>
export TEXTUS_SIE_PREBUILT_BOK_CAR_SHA256=<sha256-of-bok-car>
export TEXTUS_SIE_PREBUILT_BOK_SAR_SHA256=<sha256-of-bok-sar>
export TEXTUS_SIE_PREBUILT_BOK_FIXTURE_MANIFEST_SHA256=<sha256-of-bok-fixture-manifest-json>
docker/ks-14/scripts/run-packaged-car-mcp-demo.sh --prebuilt
```

`--prebuilt` accepts no positional arguments. It requires a non-default,
task-private warehouse and a non-project-output bundle containing
`target/cncf.d/runtime-classpath.txt` and `component.d/`. The warehouse and
bundle must each contain byte-identical, SHA-256-matching copies of the
canonical `textus-semantic-integration-engine`, `textus-scraper`, and
`textus-bok` CARs. The bundle must also already contain the explicit
`textus-bok-codex-0.1.0-SNAPSHOT.sar` whose SHA-256 is supplied above.

Prepare the runtime bundle with its explicit BoK fixture source, then prepare
the closure from an explicit task-private launcher warehouse and the Scraper
dependency cache as separate task-private inputs:

```sh
scripts/demo/prepare-runtime-dev-bundle.py \
  --runtime-classpath /absolute/path/to/runtime-classpath.txt \
  --output "$TEXTUS_SIE_PREBUILT_RUNTIME_BUNDLE" \
  --container-root /workspace/runtime-dev \
  --bok-fixture-source /absolute/path/to/bok-fixtures
../cncf-launcher/scripts/prepare-sealed-launcher.sh \
  --warehouse /absolute/path/to/task-private-launcher-warehouse \
  --output "$TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE"
scripts/demo/prepare-component-dependency-cache.py \
  --output "$TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE"
```

`TEXTUS_SIE_PREBUILT_LAUNCHER_CLOSURE` must identify a canonical existing,
task-private standalone closure containing `bin/cncf` and
`sealed-launcher.json`; its supplied SHA-256 binds the root manifest.
`TEXTUS_SIE_PREBUILT_COMPONENT_DEPENDENCY_CACHE` must contain the deterministic
`component-dependency-cache.json` manifest for exactly
`org.jsoup:jsoup:1.18.1`; its supplied SHA-256 likewise binds the root
manifest. The cache manifest lists every regular non-symlink file beneath
`cache/`, in canonical ordered paths with SHA-256 digests, including the
resolved jsoup JAR and its Coursier metadata. Before Docker ownership checks,
prebuilt admission canonicalizes both roots, rejects any ancestor or descendant
overlap with a source checkout, `target`, inherited source, or default shared
warehouse/cache location, checks each root manifest, and verifies an exact
cache-file inventory with no traversal, duplicate, symlink, special, missing,
or extra file.

The optional fixture-source preparation argument copies the supplied fixture
tree into `bok-fixture/` in the existing runtime bundle and writes the ordered,
unique, SHA-256-sealed `bok-fixture-manifest.json`. Supplying that manifest hash
is mandatory for `--prebuilt`: admission rejects malformed, missing, symlinked,
escaping, altered, or unlisted fixture content before Docker checks state. The
host-side BoK probe remains the test driver, but the prebuilt container mounts
only the sealed `runtime-bundle/bok-fixture` child and never a BoK checkout.

Prebuilt compose replaces the inherited BoK source-fixture mount with the
sealed `runtime-bundle/bok-fixture` child, mounts the sealed inputs read-only,
and executes
`/workspace/prebuilt-launcher/bin/cncf` directly with the formal
`--runtime-bundle-dir` `/workspace/runtime-dev` input. It passes the sealed
component cache plus `--textus.component.dependencies.offline=true`; runtime
does not run `cs install`, resolve or install the launcher, use a Coursier
cache/network path, or resolve component dependencies over the network. C3
supersedes C2 only for this runtime path:
the retained C2 static source boundary uses local Ivy, not Maven. No source
checkout or project runtime development directory is used in this mode;
`/workspace/runtime-dev` is the prebuilt bundle mount.

This mode neither invokes SBT nor builds, packages, publishes, creates a
runtime bundle, updates a runtime classpath, writes a SAR, or falls back to
source CARs, project `target` output, `~/.cncf/local`, a shared/public
warehouse, a shared Coursier cache, or a network dependency resolution. Invalid
input is rejected before Docker ownership checks. It keeps the normal route,
MCP, provider-ownership, container, and port-cleanup probes. This documented
contract does not claim that a live packaged acceptance session has run.

Expected prebuilt-mode markers are:

```text
SIE_PACKAGED_CAR_ROUTES_OK
BOK_CODEX_SAR_OK
SIE_PREBUILT_PACKAGED_ONLY_OK
SIE_PACKAGED_CAR_MCP_OK
```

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

When CNCF is running on the standard port `18006`, inspect the typed runtime status directly:

```sh
curl -fsS -X POST \
  -H 'Content-Type: application/json' \
  --data '{"jsonrpc":"2.0","id":"status","method":"tools/call","params":{"name":"org.simplemodeling.textus.SemanticIntegrationEngine.SemanticRetrieval.status","arguments":{"detail":"summary"}}}' \
  http://127.0.0.1:18006/mcp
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
