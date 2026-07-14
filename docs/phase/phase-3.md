# Phase 3: BoK-Grounded Component Reuse via MCP

Stage Status:
- Current status: DONE
- Current step: Phase 3 closure verified; every checklist item and final CAR
  build evidence is complete.
- Owner: Textus Semantic Integration Engine maintainers
- Update rule: Update this block when the active subphase changes, when an item
  in `phase-3-checklist.md` changes, or when verification evidence is added.
- Closure basis: This phase is DONE only when every item in
  `phase-3-checklist.md` is checked and final `sbt test cozyBuildCAR` evidence
  is recorded in this document.

## Purpose

Make the BoK the curated knowledge source used by SIE to support generative AI
during program design.

Phase 3 has two product outcomes:

1. Expose existence references for BoK-managed CAR and SAR components through
   MCP so generative AI can hand exact identities to `textus-cbd-support` for
   detailed CBD discovery and usage guidance.
2. Expose BoK-managed terminology through MCP so generative AI reasoning is
   grounded in curated definitions, aliases, relationships, evidence, and
   provenance.

Grounding means supplying explicit BoK knowledge in MCP tool results and query
context. It does not mean training, fine-tuning, or modifying model weights.

The CAR packaging and project-local build complexity blockers are closed.
Phase 3 also closes component knowledge materialization, MCP retrieval, and the
legacy SIE indexing and embedding responsibility decisions.

## Current State

The following implementation already exists:

- RDF DB and Vector DB SPI contracts with in-memory providers.
- HTTP-backed Fuseki and Chroma providers.
- Knowledge store administration operations for Fuseki and Chroma.
- BoK KnowledgeSource manifest and Cozy `metadata/glossary/terms.json`
  ingestion.
- BoK KnowledgeSource component resources for catalog, canonical project,
  repository artifact, and release metadata.
- A normalized CAR/SAR component profile reader with compatibility,
  capability, dependency, reference, freshness, evidence, provenance, and
  warning fields.
- CAR/SAR component, version, capability, dependency, and artifact projection
  into one validated KnowledgeSpace snapshot alongside glossary terms.
- Source-owned RDF and Vector dataset replacement/removal contracts with
  in-memory, Fuseki, and Chroma implementations.
- Idempotent component provider publication with observable replacement and
  removal results.
- GlossaryTerm projection into KnowledgeNodes, KnowledgeFrames, evidence, and
  provenance.
- Source-owned glossary term publication through RDF and Vector DB SPI, with a
  typed catalog committed only after the matching Vector generation succeeds.
- MCP dispatch for `sie.query`, `sie.explain`, `sie.status`, and
  `sie.ingestBokKnowledgeSource`.
- Historical MCP component reuse dispatch for `sie.searchComponents`,
  `sie.getComponent`, and `sie.recommendComponents`, now replaced at the public
  boundary by typed `searchComponentReferences` and `getComponentReference`
  operations. SIE retains the typed profile catalog internally for BoK
  materialization but no longer publishes CBD detail.
- MCP terminology grounding dispatch for `sie.searchTerms` and
  `sie.explainTerm`, with compact curated context, explicit inference, evidence,
  provenance, source links, freshness, and unreliable-result states.
- InformationSpace and KnowledgeSpace projection used by the paper import
  flow.

Verification on 2026-07-14 repaired the `Missing --save` bridge failure,
simplified the build, and produced a loadable CAR. Subphase 3.2 focused specs
then verified the explicit component metadata contract.

Component existence reference dispatch is verified through focused component
tests. Detailed catalog search, version/runtime inspection, dependency and
operation evidence, and usage guidance now belong to `textus-cbd-support`.
Terminology grounding is verified end to end through the public CNCF MCP
JSON-RPC adapter, including candidate ambiguity, exact alias ambiguity, curated
evidence, and no-match handling without generated definitions.

The CBD ownership split was verified on 2026-07-14:

- all 76 SIE tests passed;
- `cozyBuildCAR` generated
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`;
- the initialized SIE component projected exactly seven selected read-only
  knowledge/reference operations and no mutation or legacy facade operation;
- the initialized CBD component projected exactly six detailed retrieval
  operations and no catalog administration operation;
- CAR lint reported no blocking finding. The generated CAR contains
  `abi-manifest.json`; only the existing project-local release ABI baseline
  warning remains.

## Execution Procedure

The checklist IDs below refer to `phase-3-checklist.md`. The checklist is the
authoritative progress ledger.

### Subphase 3.1: Build and Packaging Baseline

Focus: restore a buildable CAR and reduce project-specific build mechanics.

Step 1 - establish the compatibility baseline (`P3-10`, `P3-11`):

- capture the supported `sbt-cozy`, Cozy CLI, Scala, and CNCF version matrix;
- reproduce and locate the missing `--save` argument at the sbt bridge
  boundary;
- align or pin compatible plugin and CLI versions;
- verify `sbt test cozyBuildCAR` before further build refactoring.

Step 2 - simplify `build.sbt` (`P3-12`, `P3-13`):

- make `project.yaml` the source of project/component identity, Scala version,
  exact development dependencies, descriptor metadata, and runtime
  compatibility;
- retain only metadata projection, resolvers, and project-specific Cozy
  settings in `build.sbt`;
- keep the exact CNCF compile dependency separate from the CNCF runtime
  minimum, excluded versions, and tested versions;
- move reusable version lookup, CAR packaging, manifest, and ServiceLoader
  behavior into `sbt-cozy`, Cozy, or generated descriptors where those tools
  own the behavior;
- remove the local `sampleVersion` helper when a standard version source is
  available;
- remove the local `BuildVersion` and ServiceLoader generators after confirming
  that the generated CAR/runtime supplies equivalent metadata and normal
  class-scan discovery;
- use the Cozy Phase 15 scaffold contract for future CAR project generation.

Step 3 - protect the simplified build (`P3-14`, `P3-15`, `P3-16`):

- verify compile, tests, generated source reuse, normal CAR discovery, CAR
  contents, and CAR startup;
- provide the project/component identity required by the CAR descriptor in
  `project.yaml`;
- do not emit ServiceLoader metadata for the single-participant
  `Component.Factory`; use normal CAR class scanning;
- verify that standard `publish` and `publishLocal` are supplied by `sbt-cozy`
  for `packaging.kind: car`;
- document the smallest supported project build template for future Cozy CAR
  projects.

### Subphase 3.2: BoK Component Metadata Contract

Focus: define an explicit, versioned metadata path for CAR/SAR information.

Step 1 - define the input contract (`P3-20`):

- consume Cozy publication metadata rather than rendered BoK HTML;
- traverse `metadata/catalog/projects`, canonical project metadata,
  `metadata/artifacts/repository`, and release metadata;
- extend the BoK KnowledgeSource manifest when component catalog resources are
  not yet discoverable through an explicit resource kind;
- define behavior for absent optional metadata, unsupported schema versions,
  stale releases, and unavailable artifacts.

Step 2 - define the normalized component profile (`P3-21`):

- component name, title, summary, description, and kind (`car` or `sar`);
- available versions, latest release, and runtime compatibility;
- service/operation capabilities and component dependencies when published;
- artifact, documentation, source, and BoK references;
- freshness, evidence, provenance, and warnings.

Step 3 - implement and validate readers (`P3-22`):

- parse fixture and live-shaped Cozy publication metadata;
- reject malformed required identities deterministically;
- preserve partial component records with warnings when optional metadata is
  missing;
- avoid downloading or inspecting CAR/SAR binaries on the normal query path.

Completion evidence:

- Cozy emits four relative component resource kinds only for generated
  publication metadata files.
- `BokComponentMetadataReader` joins those resources by canonical component
  identity and accepts both CAR and SAR profiles.
- Required identity, schema, type, and kind mismatches fail deterministically.
- Missing optional artifact, release, runtime, capability, dependency, and
  provenance fields remain observable as profile warnings.
- Live-shaped current Cozy fixtures distinguish fields emitted by the producer
  from optional enrichment fields that require a future producer extension or
  another authoritative resource.
- The static contract is recorded in
  `docs/spec/bok-component-metadata-contract.md`.

### Subphase 3.3: Component Knowledge Materialization

Focus: make component metadata retrievable through the existing provider
boundary.

Step 1 - project component records (`P3-23`):

- materialize component, version, capability, dependency, and artifact nodes;
- preserve exact source references, evidence, and ingestion provenance;
- represent CAR/SAR kind and runtime compatibility as structured facts rather
  than display-only text.

Step 2 - index and refresh (`P3-24`, `P3-25`):

- publish structured relationships through the RDF DB SPI;
- publish searchable summaries and capabilities through the Vector DB SPI;
- define idempotent refresh and removal behavior for replaced BoK metadata;
- keep the in-memory providers usable for contract tests.

Completion evidence:

- `BokComponentKnowledgeProjection` materializes component, version,
  capability, dependency, and artifact nodes plus structured relationships,
  runtime/freshness facts, evidence, provenance, and warnings.
- `ingestBokKnowledgeSource` combines glossary and component materialization
  into one validated snapshot before replacing KnowledgeSpace.
- `RdfDbProvider` and `VectorDbProvider` own dataset-scoped `replaceDataset`
  and `removeDataset` contracts.
- In-memory providers replace records without duplicates and remove stale
  records; Fuseki uses a source-owned named graph and Chroma uses source-owned
  document-set mutation endpoints.
- KnowledgeStoreAdmin and MCP ingestion responses expose component count,
  dataset identity, complete/degraded publication state, RDF/Vector status, and
  provider-specific errors. A degraded update is recovered by retrying the
  same idempotent BoK ingestion request.

### Subphase 3.4: MCP Component Reuse Tools

Focus: give generative AI a small, evidence-bearing component discovery
surface.

Step 1 - publish MCP tools (`P3-30`):

- `sie.searchComponents`: search by design requirement with optional CAR/SAR,
  runtime, capability, and version filters;
- `sie.getComponent`: return one component profile and its published
  capabilities, dependencies, versions, and references;
- `sie.recommendComponents`: rank reusable components for a set of design
  requirements and explain why each result matches.

Step 2 - define response behavior (`P3-31`, `P3-32`):

- return stable component identities and version data;
- include match rationale, source references, evidence, provenance, and
  warnings;
- distinguish exact capability matches from lexical or semantic candidates;
- return an explicit no-match result instead of inventing a component;
- present reuse as a recommendation; dependency or source-code modification
  remains the caller's responsibility.

### Subphase 3.5: MCP Terminology Grounding

Focus: make curated BoK terminology directly usable as AI reasoning context.

Step 1 - complete terminology retrieval (`P3-40`, `P3-41`):

- retain the existing glossary ingestion and KnowledgeNode projection;
- add `sie.searchTerms` for labels, aliases, definitions, categories, and
  related terms;
- add `sie.explainTerm` for one curated definition with relationships,
  evidence, provenance, and source links.

Step 2 - define grounding behavior (`P3-42`, `P3-43`):

- return a compact grounding context suitable for generative AI prompts;
- keep curated statements separate from inferred relationships;
- identify ambiguity and conflicting term candidates explicitly;
- return no-match and insufficient-evidence states without filling gaps from
  unverified model knowledge;
- test that terminology results carry BoK evidence and can be combined with
  component recommendations.

### Subphase 3.6: Legacy Provider Disposition

Focus: retain useful legacy behavior without rebuilding the standalone SIE
inside the CAR.

Step 1 - close provider responsibilities (`P3-50`, `P3-51`):

- use explicit BoK metadata readers instead of `HtmlIndexer` for BoK component
  and terminology ingestion;
- retain `HtmlIndexer` as the explicit non-BoK
  `KnowledgeStoreAdmin.indexHtmlSite` command while keeping default BoK
  ingestion metadata-only;
- keep embedding behind the Vector DB SPI and select the production embedding
  path as the `sie-embedding` adapter, separately from deterministic test
  behavior.

Step 2 - close legacy query compatibility (`P3-52`):

- do not preserve standalone `QueryAction`, HTTP/WebSocket endpoints,
  `RagResult`, or its JSON response schemas;
- define generated CML services and `sie.*` MCP tools as the canonical CAR
  contracts;
- require no legacy response adapter or golden-result compatibility suite.

### Subphase 3.7: End-to-End Verification and Closure

Focus: prove the two user outcomes through MCP and produce a distributable CAR.

Step 1 - component reuse scenario (`P3-60`):

- ingest a fixture containing both CAR and SAR publications;
- ask for capabilities needed by a program design;
- verify that MCP returns reusable candidates, versions, rationale, and source
  evidence.

Step 2 - terminology grounding scenario (`P3-61`):

- ingest representative BoK terms with aliases and relationships;
- search and explain terms through MCP;
- verify that the response distinguishes curated knowledge, inference,
  ambiguity, and no-match results.

Step 3 - release evidence (`P3-62`, `P3-63`):

- run focused unit and contract tests;
- run Fuseki/Chroma integration tests where external providers are required;
- run `sbt test cozyBuildCAR` successfully;
- inspect CAR contents and verify runtime loading;
- record command, date, test counts, CAR path, and known limitations here.

## Non-Goals

- Training, fine-tuning, or changing generative AI model weights.
- Autonomous modification of application dependencies or source code.
- Scraping rendered BoK HTML when explicit metadata is available.
- Reproducing every standalone SIE deployment detail inside the CAR.
- Product-facing demo polish and production scaling policy; those remain Phase
  4 and Phase 5 concerns.

## Verification Evidence

### Subphase 3.1 Build and Packaging Baseline

Verified on 2026-07-14 JST:

| Tool or runtime | Verified version |
|-----------------|------------------|
| Java | Eclipse Adoptium 21.0.2 |
| sbt | 1.9.7 |
| Scala | 3.3.8 |
| sbt-cozy | 0.1.14 |
| Cozy CLI | 0.2.25 |
| CNCF runtime | 0.5.1-SNAPSHOT |

Evidence:

- `project.yaml` is the source of CAR identity, Scala version, exact compile and
  test dependencies, descriptor metadata, and runtime compatibility. The exact
  CNCF build dependency is independent of the CNCF runtime minimum.
- `sbt show organization`, `name`, `version`, `scalaVersion`, and
  `libraryDependencies` resolved the `project.yaml` values, including Scala
  `3.3.8`, CAR `0.2.0-SNAPSHOT`, and CNCF `0.5.1-SNAPSHOT`.
- `sbt clean test cozyBuildCar` succeeded with 39 tests and 0 failures.
- CAR output:
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.
- The CAR contains `component-descriptor.json`, `abi-manifest.json`,
  `component/main.jar`, `web/web.yaml`, and empty config/lib/SPI placeholders.
- `sbt inspect publish` and `sbt inspect publishLocal` identify the standard
  `sbt-cozy` task definitions, so `build.sbt` does not duplicate publication
  delegation.
- The clean CAR contains the current `SemanticHttp` internal-DSL adapter and no
  removed `BuildVersion`, `ExternalProviderHttp`, or ServiceLoader classes.
- `sbt-cozy` 0.1.14 `BridgeContractSpec` passed 10 tests, including the
  `package-car --save` request contract, and this project no longer reproduces
  the former `Missing --save` failure.
- Cozy Phase 15 now generates this same `project.yaml` ownership model for both
  `cozy init component` and `cozy car-sbt-project`, including `car-sar`
  layouts.
- Cozy CAR lint completed with no FAIL findings. Remaining warnings concern
  advisory value-object refinement and the source-tree ABI manifest check; the
  generated CAR itself contains the validated ABI manifest. The mandatory
  Python CAR lint also recognizes `project.yaml` development dependencies and
  plugin-owned standard `publish` / `publishLocal` tasks, and completes with no
  FAIL findings.
- `cncf command --component-file <car> meta.help
  textus-semantic-integration-engine --format yaml` discovered
  `SemanticIntegrationEngine` and its four handwritten services.
- `cncf command --component-file <car>
  semantic-integration-engine.mcp.call-tool --name sie.status --arguments '{}'`
  returned `healthy` with `in-memory-rdf`, `in-memory-vector`, and `lexical`.

### Subphase 3.2 BoK Component Metadata Contract

Verified on 2026-07-14 JST:

- Cozy `CozyBokKnowledgeSourceSpec` passed 6 tests, including publication of
  the four relative component metadata resource kinds.
- SIE `BokComponentMetadataSpec` passed 8 tests covering live-shaped CAR/SAR
  profiles, explicit enrichment, partial optional metadata, unsupported schema,
  identity mismatch, absolute-resource rejection, BoK base traversal rejection,
  and invalid base URI containment through `Consequence`.
- Full Cozy `sbt -batch test` passed 491 tests in 38 suites.
- SIE `sbt -batch test cozyBuildCar` passed 47 tests in 6 suites and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.
- SIE resolves `goldenport-cncf 0.5.1-SNAPSHOT` from `project.yaml` and keeps
  the same version as its declared CNCF runtime minimum and tested version.
- The reader records artifact URIs but does not fetch CAR/SAR binaries.

### Subphase 3.3 Component Knowledge Materialization

Verified on 2026-07-14 JST:

- `BokComponentKnowledgeSpec` verifies valid structured snapshots, RDF/Vector
  publication, duplicate-free repeated replacement, stale-record replacement,
  and explicit removal with in-memory providers.
- `ProviderDatasetLifecycleSpec` verifies HTTP-shaped Fuseki named-graph and
  Chroma document-set replacement/removal contracts.
- `ComponentFactorySpec` verifies combined glossary/component ingestion,
  KnowledgeSpace registration, component counts, dataset identity, and both
  provider publication statuses.
- Focused Subphase 3.3 validation passed 23 tests in 3 suites, including a
  one-provider failure and idempotent degraded-state retry.
- The deployed `docker/ks-14` Chroma adapter implements dataset replacement and
  removal, deletes stale chunks by `datasetId`, and passes 2 standard-library
  lifecycle unit tests.
- Full `sbt --batch test cozyBuildCAR` validation passed 53 tests in 8 suites
  and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.
- Normal `cncf-car-lint` completed with no FAIL findings. Its remaining WARN
  entries are the source-tree ABI manifest advisory and the existing raw-string
  CML value-object advisories; the generated CAR contains its ABI manifest.

### Subphase 3.4 MCP Component Reuse Tools

Verified on 2026-07-14 JST:

- `sie.searchComponents`, `sie.getComponent`, and `sie.recommendComponents`
  are advertised and executed through the existing MCP `callTool` operation.
- Component ingestion replaces a typed dataset-scoped catalog without parsing
  provider metadata strings back into component profiles.
- Search and recommendation use Vector DB SPI results for semantic candidates
  while exact identity, capability, version, kind, and runtime compatibility
  checks remain deterministic.
- Semantic candidates require a normalized provider score of at least `0.6`,
  so low-score Chroma nearest neighbours remain explicit `no-match` results.
- Typed catalog generations advance only after the corresponding Vector
  replacement succeeds; degraded updates retain the previous catalog/Vector
  generation until an idempotent retry succeeds.
- Runtime compatibility filters compare numeric core and prerelease
  identifiers, including RC, SNAPSHOT, minimum, maximum, and exclusion
  boundaries.
- MCP results expose complete component identity, versions, runtime
  compatibility, capabilities, dependencies, references, freshness, evidence,
  provenance, warnings, match kind, score, matched requirements, and rationale.
- Exact and candidate results are distinct; unavailable identities, versions,
  and unrelated requirements return explicit `no-match` results.
- Focused `BokComponentRetrievalSpec` and `ComponentFactorySpec` validation
  passed 22 tests in 2 suites.
- Review-fix focused validation passed 28 tests in 3 suites, covering the
  provider score threshold, catalog/Vector generation commit, and
  qualifier-aware runtime version boundaries.
- Full `sbt --batch test cozyBuildCAR` validation passed 60 tests in 9 suites
  and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.

### Subphase 3.5 MCP Terminology Grounding

Verified on 2026-07-14 JST:

- BoK glossary terms replace separate source-owned RDF and Vector datasets;
  the typed term catalog advances only after the corresponding Vector
  replacement succeeds.
- `sie.searchTerms` searches identity, label, reading, alias, definition,
  category, and related-reference text through deterministic identity checks
  and Vector DB SPI candidates.
- `sie.explainTerm` returns exact curated definitions and never constructs a
  definition from unverified model knowledge.
- MCP `groundingContext` keeps curated statements separate from provider-backed
  inferred relationships and includes score and rationale for every inference.
- Results include aliases, curated relationships, source links, evidence,
  provenance, observed-at-ingestion freshness, and quality warnings.
- Result status distinguishes `matched`, `ambiguous`, `conflict`,
  `insufficient-evidence`, and `no-match`; each match remains classified as
  `exact` or `candidate`.
- The MCP component spec verifies that terminology grounding and component
  recommendation retain independent BoK evidence in one ingested runtime.
- Focused `BokTermRetrievalSpec` and `ComponentFactorySpec` validation passed
  28 tests in 2 suites.
- Full `sbt --batch test cozyBuildCAR` validation passed 69 tests in 10 suites
  and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.

### Subphase 3.6 Legacy Provider Disposition

Verified on 2026-07-14 JST:

- `docs/spec/legacy-provider-disposition.md` records the approved ownership and
  compatibility decisions.
- `KnowledgeStoreAdmin.indexHtmlSite` retains optional non-BoK HTML indexing as
  an explicit command. It follows bounded same-origin HTML resources and
  replaces one source-owned Vector dataset through the provider contract.
- Default BoK ingestion remains metadata-first and never invokes the HTML
  indexer or fetches rendered pages.
- `HtmlSiteIndexerSpec` verifies same-origin HTML filtering, source-owned Vector
  dataset replacement, and dormant indexing during default BoK metadata reads.
- `ComponentFactorySpec` verifies the generated `indexHtmlSite` operation and
  handwritten administration action wiring.
- Production embedding is owned by the Vector DB provider adapter. The
  `sie-embedding` adapter owns model selection, vectors, retries, and
  credentials, while the in-memory provider remains deterministic and lexical.
- OpenAI and OSS embedding clients are not migrated into the CAR.
- Standalone query endpoints, `QueryAction`, `RagResult`, and their JSON schemas
  have no compatibility contract. Generated CML services and `sie.*` MCP tools
  are canonical.
- No legacy query adapter or golden-result compatibility suite is required.
- `McpTool` and `RdfConcept` CML attributes use eight explicit semantic
  datatypes. Generated Scala remains source-compatible with the previous
  `String` representation, and normal CAR lint reports no raw-string warnings.
- Full `sbt --batch test cozyBuildCAR` validation passed 72 tests in 11 suites
  and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.

### Subphase 3.7 Component Reuse End-to-End (`P3-60`)

Verified on 2026-07-14 JST:

- One BoK KnowledgeSource fixture publishes a `textus-account` CAR and a
  `textus-runtime` SAR through the private
  `KnowledgeStoreAdmin.ingestBokKnowledgeSource` operation; the response
  reports two component profiles.
- Public CNCF `McpJsonRpcAdapter` `tools/list` exposes only the typed
  `searchComponentReferences` and `getComponentReference` operations for this
  capability. Knowledge-store administration and the former detailed CBD tools
  remain private.
- Public JSON-RPC `tools/call` resolves the CAR `signup` capability and the SAR
  `executeWorkflow` capability independently with exact classification,
  expected kind, identity, version, rationale, and evidence.
- Exact lookup returns the selected CAR as a compact `ComponentReference`
  without compatibility, dependency, capability, operation, artifact, manual,
  or usage-guidance detail. Those fields remain owned by `textus-cbd-support`.
- Focused `ComponentFactorySpec` validation passed 25 tests in 1 suite.
- Full `sbt --batch test cozyBuildCAR` validation passed 76 tests in 11 suites
  and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.

### Subphase 3.7 Terminology Grounding End-to-End (`P3-61`)

Verified on 2026-07-14 JST:

- One BoK KnowledgeSource fixture publishes two curated terms that share the
  `Platform` alias and the same semantic definition through the private
  `KnowledgeStoreAdmin.ingestBokKnowledgeSource` operation.
- Public CNCF `McpJsonRpcAdapter` `tools/list` exposes
  `SemanticIntegrationEngine.SemanticRetrieval.searchTerms` and
  `SemanticIntegrationEngine.SemanticRetrieval.explainTerm` without exposing
  `KnowledgeStoreAdmin` operations.
- Public JSON-RPC `tools/call` returns two provider-backed `candidate` results
  with inference rationale for semantic search and two `exact` results for the
  shared alias. The compact result preserves the curated definition and
  `evidence_uri` using the canonical snake-case wire contract.
- An unknown term returns `no-match`, no result records, and no generated
  definition.
- Focused `ComponentFactorySpec` validation passed 25 tests in 1 suite.
- Final `sbt --batch test cozyBuildCAR` validation passed 76 tests in 11 suites
  and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.
- Normal `cncf-car-lint` completed with no FAIL findings. Only the existing
  project-local ABI manifest advisory remains; the generated CAR descriptor
  and artifact contract pass lint.

Subphase 3.1 through Subphase 3.7 are complete. Every Phase 3 checklist item is
checked and Phase 3 is `DONE`.

## Handoff

Phase 4 can now start. It will turn the verified
component reuse and terminology grounding scenarios into repeatable development
and demo surfaces without changing the Phase 3 knowledge contracts.
