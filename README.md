# Textus Semantic Integration Engine

Textus Semantic Integration Engine is a Cozy-generated CAR component for
knowledge-grounded retrieval. It is the CAR version of the former standalone
Semantic Integration Engine, with the component boundary defined in CML and the
current executable behavior supplied by handwritten Scala runtime code.

## Position

Textus has three stages: Information, Idea and Fact. SIE covers the middle one.

| Stage | Component |
| --- | --- |
| Information: knowledge that a person has confirmed and registered | Textus Knowledge Workbench |
| Idea: the abstraction over Information, terms in a Body of Knowledge (BoK) and Entities, joined in the IdeaSpace | SIE |
| Fact: the unit of meaning for rules and generative AI | [Textus Fact Lens](https://github.com/asami/textus-fact-lens) |

Building and searching the IdeaSpace is planned and not implemented. The current version
provides the retrieval services described below.

Component:
- artifact: `textus-semantic-integration-engine`
- package: `org.simplemodeling.textus.semanticintegration`
- version: `0.2.0-SNAPSHOT`

## First Success

Build and verify the generic SIE CAR from the repository root:

```sh
sbt --batch test cozyBuildCAR
```

This runs the external-service-free in-memory specifications and builds
`target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car` through the
declared Cozy artifact route.

To run the composed BoK MCP development SAR, use the compatibility entrypoint:

```sh
scripts/demo/run-local-mcp-demo.sh
```

It delegates to the operational SAR in the sibling `textus-bok` repository,
uses SIE's standard port `18006`, and exposes four BoK-owned reads beside SIE's
three generic reads.

Success ends with:

```text
BOK_CODEX_SAR_OK endpoint=http://127.0.0.1:18006/mcp bok_tools=4 legacy_sie_bok_tools=0
Textus BoK Codex SAR ready: http://127.0.0.1:18006/mcp
```

The server remains available for Codex after startup. Use
`scripts/demo/run-local-mcp-demo.sh status` or `stop` for lifecycle operations.
The default is SIE's standard port `18006`; set `CNCF_SERVER_PORT` only when a
separate local deployment requires another port.

## Current CAR

The `SemanticIntegrationEngine` component exposes these services:

- `SemanticRetrieval`: register sources, index documents, query semantic
  context, explain entities, rebuild index state, observe/cancel/retry rebuild
  jobs, and report runtime status.
- `Mcp`: compatibility initialize, tool-listing, and tool-call facade backed by
  the same retrieval runtime. CNCF `/mcp` publishes the selected typed
  `SemanticRetrieval` operations instead of this facade.
- `KnowledgeStoreAdmin`: provider initialization/rebuild and explicit optional
  HTML indexing operations.
- `InformationImport`: provider-backed publication of paper information and
  optional KnowledgeSpace registration.

The default runtime is local and provider-neutral:

- graph: memory
- vector: memory
- embedding: lexical
- document input: direct source content

Provider-backed validation is available for KS-14:

- graph: Fuseki
- vector: Chroma through the `sie-embedding` adapter
- embedding: deterministic adapter-local similarity representation

CAR/SAR provider selection uses the CNCF resolved-configuration keys below.
Pass them as `--textus.sie.*=...` arguments or through a CNCF configuration
file. The KS-14 local launcher accepts the matching `TEXTUS_SIE_*` environment
variables and translates them to those resolved-configuration keys:

The CNCF launcher accepts those command-line arguments and resolves mounted
configuration through its launcher configuration. KS-14 supplies the mounted
configuration so provider selection remains CNCF configuration rather than JVM
process state.

- `textus.sie.rdf-db` / `TEXTUS_SIE_RDF_DB`
- `textus.sie.vector-db` / `TEXTUS_SIE_VECTOR_DB`
- `textus.sie.fuseki.endpoint` / `TEXTUS_SIE_FUSEKI_ENDPOINT`
- `textus.sie.fuseki.dataset` / `TEXTUS_SIE_FUSEKI_DATASET`
- `textus.sie.fuseki.service.mode` (`external` or `managed`)
- `textus.sie.fuseki.service.image` (required for `managed`)
- `textus.sie.fuseki.service.volume-name`
- `textus.sie.fuseki.service.startup-timeout-seconds`
- `textus.sie.chroma.endpoint` / `TEXTUS_SIE_CHROMA_ENDPOINT`
- `textus.sie.chroma.collection` / `TEXTUS_SIE_CHROMA_COLLECTION`
- `textus.sie.chroma.service.mode` (`external` or `managed`)
- `textus.sie.chroma.service.image` (required for `managed`)
- `textus.sie.chroma.service.volume-name`
- `textus.sie.chroma.service.startup-timeout-seconds`
- `textus.sie.provider.timeout-seconds` /
  `TEXTUS_SIE_PROVIDER_TIMEOUT_SECONDS`
- `textus.sie.retrieval.default-limit` /
  `TEXTUS_SIE_RETRIEVAL_DEFAULT_LIMIT`
- `textus.sie.retrieval.maximum-limit` /
  `TEXTUS_SIE_RETRIEVAL_MAXIMUM_LIMIT`
- `textus.sie.chunking.default-size` /
  `TEXTUS_SIE_CHUNKING_DEFAULT_SIZE`
- `textus.sie.chunking.default-overlap` /
  `TEXTUS_SIE_CHUNKING_DEFAULT_OVERLAP`
- `textus.sie.chunking.maximum-size` /
  `TEXTUS_SIE_CHUNKING_MAXIMUM_SIZE`
- `textus.sie.chunking.maximum-overlap` /
  `TEXTUS_SIE_CHUNKING_MAXIMUM_OVERLAP`
- `textus.sie.indexing.maximum-document-characters` /
  `TEXTUS_SIE_INDEXING_MAXIMUM_DOCUMENT_CHARACTERS`
- `textus.sie.indexing.maximum-chunks-per-document` /
  `TEXTUS_SIE_INDEXING_MAXIMUM_CHUNKS_PER_DOCUMENT`
- `textus.sie.indexing.maximum-documents-per-dataset` /
  `TEXTUS_SIE_INDEXING_MAXIMUM_DOCUMENTS_PER_DATASET`
- `textus.sie.indexing.maximum-chunks-per-dataset` /
  `TEXTUS_SIE_INDEXING_MAXIMUM_CHUNKS_PER_DATASET`
- `textus.sie.indexing.maximum-provider-documents` /
  `TEXTUS_SIE_INDEXING_MAXIMUM_PROVIDER_DOCUMENTS`
- `textus.sie.indexing.maximum-provider-chunks` /
  `TEXTUS_SIE_INDEXING_MAXIMUM_PROVIDER_CHUNKS`
- `textus.sie.rebuild.batch-size` /
  `TEXTUS_SIE_REBUILD_BATCH_SIZE`
- `textus.sie.rebuild.maximum-concurrent-jobs` /
  `TEXTUS_SIE_REBUILD_MAXIMUM_CONCURRENT_JOBS`
- `textus.sie.embedding.protocol-version` /
  `TEXTUS_SIE_EMBEDDING_PROTOCOL_VERSION`
- `textus.sie.embedding.model` / `TEXTUS_SIE_EMBEDDING_MODEL`
- `textus.sie.embedding.dimensions` / `TEXTUS_SIE_EMBEDDING_DIMENSIONS`
- `textus.sie.embedding.request-batch-size` /
  `TEXTUS_SIE_EMBEDDING_REQUEST_BATCH_SIZE`
- `textus.sie.embedding.timeout-seconds` /
  `TEXTUS_SIE_EMBEDDING_TIMEOUT_SECONDS`

The retrieval, chunking, per-document indexing, aggregate provider-capacity,
rebuild, and production embedding defaults and supported bounds are defined in
`docs/spec/semantic-retrieval-operational-bounds.md`. CAR/SAR ActionCalls use
CNCF resolved parameters for these values; the standalone property/environment
loader is not consulted during an ActionCall.

RDF, Vector, and optional rendered-HTML ingestion are explicit
`KnowledgeStoreAdmin` procedures. Physical Fuseki datasets and Chroma
collections are distinct from the stable logical `datasetId`. The operation
sequence and verification rules are defined in
`docs/spec/provider-administration-procedures.md`.

## Legacy SIE Boundary

The CAR does not preserve the standalone SIE query API or `RagResult` JSON
schema. Its generated CML services and typed CNCF MCP operations are the
canonical contracts.

BoK source interpretation and metadata normalization are owned by `textus-bok`.
SIE accepts provider-neutral datasets through `KnowledgeFederation`; it does
not interpret glossary or CAR/SAR metadata. Optional HTML indexing remains
available only through the explicit `KnowledgeStoreAdmin.indexHtmlSite`
command. Production embedding is owned by the Vector DB provider adapter; the
CAR does not embed an OpenAI or OSS embedding client. The complete boundary is
recorded in `docs/design/knowledge-federation-bok-boundary.md`.

Chroma-compatible adapters bind each collection to an exact embedding protocol,
model, and dimension count. Existing collections with missing or mismatched
identity require explicit migration or rebuild and are never reused silently.

## Development Workflow

Use the normal Cozy/SBT workflow:

- `sbt cozyGenerate`
- `sbt compile`
- `sbt test`
- `sbt cozyBuildCAR`

The standard repository verification command is:

```sh
sbt --batch test cozyBuildCAR
```

Generated Scala sources are written under
`target/scala-3.3.8/src_managed/main/scala`.

The CAR archive is produced under `target/` with the project artifact name and
version.

## CAR Registration Preparation

`project.yaml` is the source of truth for CAR identity, the Scala and Cozy
development toolchain, direct build dependencies, descriptor metadata, and
runtime compatibility.
The exact CNCF version under `build.dependencies.compile` records the version
used to compile and test this CAR. `packaging.car.runtime.cncf` independently
records the versions required to run it. Component-owned runtime dependencies
are not declared because the normal runtime libraries are supplied by CNCF.

`src/main/catalog/car/textus-semantic-integration-engine.yaml` records the
already published CAR versions. The current `0.2.0-SNAPSHOT` build remains a
development line and is not added to the published catalog until the `0.2.0`
release.

This repository uses `sbt-cozy 0.1.15-SNAPSHOT` with Cozy runtime
`0.3.0-SNAPSHOT`. `build.cozyVersion` selects that development runtime through
the Cozy launcher independently from CAR runtime compatibility. The plugin owns
source generation, generated CML model-metadata transport, and CAR packaging,
including the canonical `cozyBuildCAR`, `cozyPublishCar`, and
`cozyPublishLocalCar` tasks.

The generated CAR ABI is derived from canonical CML metadata and includes
service-qualified operations plus request, response, value, and entity field
contracts. Component ABI dependency ranges are declared separately under
`packaging.car.abi.dependencies` in `project.yaml`; build and CAR-local JVM
libraries are not treated as component ABI dependencies.

After an actual CAR release, retain the exact generated and embedded manifest
at `src/main/car/<version>/abi-manifest.json`. Cozy selects the nearest lower
released SemVer baseline, including prerelease ordering while excluding
`SNAPSHOT` directories, and compares the full generated surface. No baseline is
created for the current unreleased `0.2.0-SNAPSHOT` line.

The minimal project build shape is:

- CAR identity, Scala and Cozy development versions, direct dependencies,
  descriptor metadata, and runtime compatibility in `project.yaml`;
- dependency-coordinate conversion in `project/ProjectYamlBuild.scala`;
- plugin enablement and project metadata projection in `build.sbt`;
- standard `publish` / `publishLocal` delegation supplied by `sbt-cozy` for
  projects whose packaging kind is `car`.

This is also the standard Cozy Phase 15 scaffold shape generated by
`cozy init component` and `cozy car-sbt-project`; it is no longer an
SIE-specific build convention.

Projects must not add local source generators for build metadata or
ServiceLoader files. Normal CAR loading discovers the generated component and
handwritten factory from `component/main.jar`.

Local operator settings such as warehouse and publication output paths belong in
`.cozy/config.yaml`. That directory is intentionally ignored by Git.

Preparation checks:

```sh
sbt --batch test cozyBuildCAR
jar tf target/textus-semantic-integration-engine-*.car | sort
```

HTML fetching and visible-text extraction are provided through the
`TextusScraperApi` socket. The assembly descriptor and sbt-cozy CAR dependency
therefore include `textus-scraper`; SIE does not depend on or bundle `jsoup`.
Representative packaged-CAR verification is the release gate for this
component API boundary. CNCF runtime compatibility remains recorded separately
in `project.yaml` and the CAR catalog; runtime libraries are provided by the
selected CNCF runtime.

Phase 3 does not publish the `0.2.0-SNAPSHOT` CAR. During the later `0.2.0`
release, publish with:

```sh
sbt cozyPublishCar
```

`cozyPublishCar` builds or publishes the CAR, updates the source catalog, writes
the warehouse catalog, and generates derived `maven-metadata.xml`. The release
verification should confirm that versionless startup works after the warehouse
output has been uploaded or synced:

```sh
textus server textus-semantic-integration-engine
```

After the release CAR is published, validate it with the Docker full-stack flow
below.

## Verification Modes

All commands below are lifecycle entrypoints and must be run from the repository
root. They refuse to reuse an unowned CNCF server.

### 1. Local In-Memory

```sh
scripts/demo/run-local-mcp-demo.sh
```

Use this for the first success and the normal development loop. It starts the
Textus BoK operational SAR and verifies metadata ingestion plus the BoK-owned
public MCP contract. Expected final marker: `BOK_CODEX_SAR_OK`.

### 2. Stores-Only

```sh
docker/ks-14/scripts/run-ki10-smoke.sh
```

Use this to run CNCF locally against KS-14 Fuseki and the Chroma-compatible
`sie-embedding` adapter in Docker. It verifies provider-backed information
import, typed MCP BoK retrieval, KnowledgeSpace state, metadata-only ingestion,
and the explicit HtmlIndexer boundary. Expected markers include
`BOK_CODEX_SAR_OK`, `SIE_HTML_INDEX_BOUNDARY_OK`, and `KI10_SMOKE_OK`.
The owned local CNCF server is removed; the external store containers remain
available for subsequent provider tests.

To verify only the provider-neutral `KnowledgeFederation` component contract
against those stores, run:

```sh
docker/ks-14/scripts/run-generic-federation-smoke.sh
```

This explicit suite covers replacement, restart inspection, query, explain,
status, rebuild, and removal through generated ActionCalls. Expected final
marker: `SIE_GENERIC_FEDERATION_PROVIDER_OK`. Normal `sbt test` does not require
the external stores; it cancels this dedicated suite unless the runner enables
the provider-backed profile.

### 3. Packaged CAR Full Stack

```sh
docker/ks-14/scripts/run-packaged-car-mcp-demo.sh
```

Use this for artifact and deployment-path verification. The lifecycle builds
and publishes the exact SIE, BoK, and scraper CARs to the selected local
warehouse (default `~/.cncf/local`), packages the BoK-owned subsystem descriptor
as a SAR, and runs Dockerized CNCF with the project-verified runtime. It checks
the BoK primary Help and Manual, generic SIE plus BoK OpenAPI operations, the
seven-tool JSON-RPC MCP contract, and provider-backed BoK replacement. Expected
final markers include `SIE_PACKAGED_CAR_ROUTES_OK`, `BOK_CODEX_SAR_OK`, and
`SIE_PACKAGED_CAR_MCP_OK`.

The lifecycle activates a packaged-only Compose override: CNCF, Fuseki, the
seed task, and the embedding adapter share one network namespace, with provider
endpoints configured as literal loopback addresses in the mounted CNCF config.
This permits development HTTP only inside that sidecar boundary; non-loopback
provider endpoints still require HTTPS. The lifecycle removes its CNCF
container, temporary runtime bundle, and fixture provider datasets while leaving
the reusable Fuseki and embedding-store containers running. Override the
warehouse with `TEXTUS_SIE_WAREHOUSE` and the default packaged server port
`18006` with `TEXTUS_SIE_CNCF_PORT`.

### 4. Representative Multi-Component SAR

```sh
scripts/phase5/check-cbd-sie-composition.sh
```

Use this Phase 6 gate to build and load SIE, `textus-bok`,
`textus-cbd-support`, and scraper CARs as distinct main components in one SAR.
The shared `/mcp` route exposes 12 CBD Support reads, four BoK reads, and three
generic SIE reads on the standard port `18006`. The four-profile matrix verifies
global, service, and operation narrowing, stable collision-free identities, and
denial of 16 non-public administration or mutation operations. The workflow
grounds terminology and discovers CAR/SAR existence through `textus-bok`, then
hands the exact identity to CBD Support for detail and usage guidance. SIE owns
only generic federation and retrieval in this composition.

CBD Support also owns `scripts/check-cbd-standalone.sh` in its repository. That
one-main-component SAR loads no SIE CAR, route, provider, or copied storage and
proves that an authorized component catalog alone supplies exact component
detail and attributable usage guidance through CBD Support `/mcp`.

Detailed KS-14 prerequisites, provider endpoints, diagnostics, and maintenance
commands are documented in `docker/ks-14/README.md`.

## BoK Ownership Boundary

SIE does not own BoK source schemas, terminology, CAR/SAR existence records, or
their MCP response models. `textus-bok` reads BoK metadata through the CNCF
resource DSL, publishes provider-neutral datasets through SIE's component API,
and exposes `searchTerms`, `explainTerm`, `searchComponentReferences`, and
`getComponentReference` through its own MCP service.

`textus-cbd-support` independently owns component detail, compatibility,
operations, dependencies, manuals, and usage guidance. The composed workflow
uses a BoK existence identity as the handoff key; neither SIE nor `textus-bok`
copies CBD detail. See
`docs/design/knowledge-federation-bok-boundary.md` for the normative ownership
and dependency direction.

## Development Plan

Development state is tracked under `docs/phase/`.

- Phase 1: CAR Component Baseline
- Phase 2: Provider SPI and Descriptor Binding
- Phase 3: BoK-Grounded Component Reuse via MCP (DONE)
- Phase 4: Development/Demo Verification Surface (DONE)
- Phase 4.5: Operational Smoke Trial (DONE)
- Phase 5: Product Integration and Runtime Hardening (DONE; public CAR
  publication deferred to a later release track)
- Phase 6: Knowledge Federation Boundary and BoK Extraction (DONE; public CAR
  publication deferred to a later release track)

The long-term strategy is documented in
`docs/strategy/semantic-integration-engine-development-strategy.md`.
