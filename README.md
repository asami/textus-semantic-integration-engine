# Textus Semantic Integration Engine

Textus Semantic Integration Engine is a Cozy-generated CAR component for
knowledge-grounded retrieval. It is the CAR version of the former standalone
Semantic Integration Engine, with the component boundary defined in CML and the
current executable behavior supplied by handwritten Scala runtime code.

Component:
- artifact: `textus-semantic-integration-engine`
- package: `org.simplemodeling.textus.semanticintegration`
- version: `0.2.0-SNAPSHOT`

## First Success

Start the external-service-free BoK MCP SAR from the repository root:

```sh
scripts/demo/run-local-mcp-demo.sh
```

This compatibility entrypoint delegates to the operational SAR owned by the
sibling `textus-bok` repository. The SAR uses in-memory RDF and Vector providers,
loads metadata without rendered HTML, exposes the four BoK-owned read tools,
and keeps SIE's generic retrieval tools in the same subsystem. It does not
require Docker, Fuseki, Chroma, or provider credentials.

Success ends with:

```text
BOK_CODEX_SAR_OK endpoint=http://127.0.0.1:18005/mcp bok_tools=4 legacy_sie_bok_tools=0
Textus BoK Codex SAR ready: http://127.0.0.1:18005/mcp
```

The server remains available for Codex after startup. Use
`scripts/demo/run-local-mcp-demo.sh status` or `stop` for lifecycle operations.
The default is SIE's standard port `18005`; set `CNCF_SERVER_PORT` only when a
separate local deployment requires another port.

## Current CAR

The `SemanticIntegrationEngine` component exposes these services:

- `SemanticRetrieval`: register sources, index documents, query semantic
  context, explain entities, rebuild index state, observe/cancel/retry rebuild
  jobs, and report runtime status.
- `Mcp`: compatibility initialize, tool-listing, and tool-call facade backed by
  the same retrieval runtime. CNCF `/mcp` publishes the selected typed
  `SemanticRetrieval` operations instead of this facade.
- `KnowledgeStoreAdmin`: provider initialization/rebuild, BoK metadata
  ingestion, and explicit optional HTML indexing operations.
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

The direct JVM launcher accepts those command-line arguments. The packaged
Docker `textus` launcher instead reads the mounted `.textus/config.yaml` file;
KS-14 supplies that file so provider selection remains CNCF configuration rather
than JVM process state.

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
sequence, verification rules, and metadata-only BoK default are defined in
`docs/spec/provider-administration-procedures.md`.

## Legacy SIE Boundary

The CAR does not preserve the standalone SIE query API or `RagResult` JSON
schema. Its generated CML services and typed CNCF MCP operations are the
canonical contracts.

BoK ingestion uses explicit glossary and CAR/SAR publication metadata and does
not fetch rendered pages. Optional non-BoK HTML indexing remains available only
through the explicit `KnowledgeStoreAdmin.indexHtmlSite` command. Production
embedding is owned by the Vector DB provider adapter; the CAR does not embed an
OpenAI or OSS embedding client. The complete decision is recorded in
`docs/spec/legacy-provider-disposition.md`.

Chroma-compatible adapters bind each collection to an exact embedding protocol,
model, and dimension count. Existing collections with missing or mismatched
identity require explicit migration or rebuild and are never reused silently.

## Development Workflow

Use the normal Cozy/SBT workflow:

- `sbt cozyGenerate`
- `sbt compile`
- `sbt test`
- `sbt cozyBuildCar`

The standard repository verification command is:

```sh
sbt test cozyBuildCar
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
including the canonical `cozyBuildCar`, `cozyPublishCar`, and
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
sbt test cozyBuildCar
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
export COZY_RUNTIME_DEV_DIR=/absolute/path/to/cozy
docker/ks-14/scripts/run-generic-federation-smoke.sh
```

This explicit suite covers replacement, restart inspection, query, explain,
status, rebuild, and removal through generated ActionCalls. Expected final
marker: `SIE_GENERIC_FEDERATION_PROVIDER_OK`. Normal `sbt test` does not require
the external stores; it cancels this dedicated suite unless the runner enables
the provider-backed profile. The Cozy source runtime is currently explicit
because the declared `0.3.0-SNAPSHOT` artifact route has a known binary-linkage
failure; the runner fails before starting stores when the override is absent.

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
`18005` with `TEXTUS_SIE_CNCF_PORT`.

### 4. Representative Multi-Component SAR

```sh
scripts/phase5/check-cbd-sie-composition.sh
```

Use this focused Phase 5 gate to build the current SIE and
`textus-cbd-support` CARs, load both as distinct main components in one SAR,
and verify their shared `/mcp` route. The check expects six CBD Support tools
and seven SIE tools with stable `component.service.operation` identities in
lexical order, rejects duplicates and administration tools, and proves that
catalog and development-directory evidence remains CBD-owned while semantic
evidence remains SIE-owned. The complete publication-policy profile matrix
is owned by `scripts/check-cbd-sie-sar.sh` in the `textus-cbd-support`
repository. It verifies global, service, and operation disable controls and
rejects all 13 non-public administration, ingestion, rebuild, import, and
legacy-facade operations through the shared MCP invocation route. The baseline
also grounds a BoK term through SIE, verifies an exact existence-only CAR
reference, and hands that identity to CBD Support for catalog detail, observed
operation metadata, and attributable usage guidance. The design-flow probe
allows only the CML reference handoff fields in SIE search and exact-lookup
responses.

CBD Support also owns `scripts/check-cbd-standalone.sh` in its repository. That
one-main-component SAR loads no SIE CAR, route, provider, or copied storage and
proves that an authorized component catalog alone supplies exact component
detail and attributable usage guidance through CBD Support `/mcp`.

Detailed KS-14 prerequisites, provider endpoints, diagnostics, and maintenance
commands are documented in `docker/ks-14/README.md`.

## BoK Component Metadata

SIE reads CAR/SAR publication knowledge from relative resources declared by a
BoK `cncf.knowledge-source.v1` manifest. Cozy publishes catalog, canonical
project, repository artifact, and release history resources; SIE joins them
into evidence-bearing component profiles without scraping HTML or downloading
CAR/SAR archives. The normative resource and profile contract is documented in
`docs/spec/bok-component-metadata-contract.md`.

`ingestBokKnowledgeSource` materializes those profiles together with glossary
terms in one KnowledgeSpace snapshot. Component, version, capability,
dependency, and artifact structure is replaced as one source-owned RDF dataset,
while searchable component summaries and capabilities are replaced as one
source-owned Vector dataset. Repeated ingestion is idempotent, and replacement
or removal of BoK component metadata removes stale provider records.

The request field remains `baseUri` for the current operation schema, but it is
handled as a CNCF resource reference rather than an ambient filesystem path.
Production deployments should use `urn:textus:<namespace>:<resource-id>` and
bind its namespace through CNCF resource configuration. The same logical
reference can use deterministic in-memory content in executable specifications.
Provider mutations return `complete` only when both RDF and Vector updates
succeed. A one-sided failure returns `degraded` with provider-specific errors;
the same idempotent ingestion request is the recovery operation.

After ingestion, SIE exposes only BoK-managed component existence through:

- `searchComponentReferences`: searches CAR/SAR existence and returns a small,
  evidence-bearing `ComponentReference`;
- `getComponentReference`: resolves one exact existence reference by name,
  optional version, and optional CAR/SAR kind. Pass the kind returned by search
  whenever CAR and SAR identities share a name and version.

The legacy internal MCP facade uses the compatibility names
`sie.searchComponentReferences` and `sie.getComponentReference`. CNCF `/mcp`
publishes the typed `SemanticRetrieval` operations directly. The former
`sie.searchComponents`, `sie.getComponent`, and `sie.recommendComponents`
detailed tools are no longer advertised.

`ComponentReference` contains source/catalog identity when available,
organization, name, title, CAR/SAR kind, selected version, and evidence URI. It
does not contain compatibility, capabilities, dependencies, operations,
artifacts, manuals, or reuse guidance. Those development-oriented details are
owned by the independent `textus-cbd-support` CAR, which reads
simplemodeling.org and configured component catalogs directly. Missing
identities and unrelated requirements return `no-match`; SIE does not construct
synthetic component references.

The typed catalog advances only after the matching Vector dataset replacement
succeeds. A degraded Vector update keeps the previous profile generation paired
with the previous Vector generation until the same idempotent ingestion request
succeeds on retry.

Glossary ingestion also replaces a separate source-owned RDF and Vector term
dataset. The typed term catalog advances only with the matching Vector
generation and is exposed through typed `SemanticRetrieval` operations and the
legacy internal MCP facade:

- `sie.searchTerms`: searches identities, labels, readings, aliases,
  definitions, categories, and related references with an optional category
  filter;
- `sie.explainTerm`: returns one curated definition or an explicit ambiguity,
  conflict, insufficient-evidence, or no-match state.

Terminology responses contain compact `groundingContext` data for generative AI
prompts. BoK definitions and explicit relationships are returned as curated
statements, while Vector DB SPI candidates are isolated under inferred
relationships with their score and rationale. Each result carries aliases,
source links, evidence, provenance, ingestion freshness, and quality warnings.
SIE never fills missing definitions from model knowledge.

## Development Plan

Development state is tracked under `docs/phase/`.

- Phase 1: CAR Component Baseline
- Phase 2: Provider SPI and Descriptor Binding
- Phase 3: BoK-Grounded Component Reuse via MCP (DONE)
- Phase 4: Development/Demo Verification Surface (DONE)
- Phase 4.5: Operational Smoke Trial (DONE)
- Phase 5: Product Integration and Runtime Hardening (DONE; public CAR
  publication deferred to a later release track)

The long-term strategy is documented in
`docs/strategy/semantic-integration-engine-development-strategy.md`.
