# Phase 3: BoK-Grounded Component Reuse via MCP

Stage Status:
- Current status: IN_PROGRESS
- Current step: Subphase 3.2 - define the BoK CAR/SAR component metadata
  contract.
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

1. Expose information about BoK-managed CAR and SAR components through MCP so
   generative AI can discover existing capabilities and recommend component
   reuse before proposing new implementation.
2. Expose BoK-managed terminology through MCP so generative AI reasoning is
   grounded in curated definitions, aliases, relationships, evidence, and
   provenance.

Grounding means supplying explicit BoK knowledge in MCP tool results and query
context. It does not mean training, fine-tuning, or modifying model weights.

The phase also closes the current delivery blockers: CAR packaging failure,
project-local `build.sbt` complexity, and unresolved legacy SIE indexing and
embedding responsibilities.

## Current State

The following implementation already exists:

- RDF DB and Vector DB SPI contracts with in-memory providers.
- HTTP-backed Fuseki and Chroma providers.
- Knowledge store administration operations for Fuseki and Chroma.
- BoK KnowledgeSource manifest and Cozy `metadata/glossary/terms.json`
  ingestion.
- GlossaryTerm projection into KnowledgeNodes, KnowledgeFrames, evidence, and
  provenance.
- MCP dispatch for `sie.query`, `sie.explain`, `sie.status`, and
  `sie.ingestBokKnowledgeSource`.
- InformationSpace and KnowledgeSpace projection used by the paper import
  flow.

Verification on 2026-07-14 produced 39 successful tests. CAR packaging then
failed with `Missing --save` while using `sbt-cozy 0.1.8` and `cozy 0.2.25`.

The main capability gaps are:

- no BoK CAR/SAR component catalog reader or component KnowledgeNode profile;
- no MCP component search/detail/recommendation tools;
- no dedicated MCP terminology search/explanation profile;
- no recorded disposition for legacy `HtmlIndexer`, embedding, and legacy
  query compatibility;
- duplicated project-local build mechanics and a broken CAR packaging bridge.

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
- decide whether `HtmlIndexer` remains as a non-BoK document provider or is
  retired, and record the decision with tests or a deferred target;
- keep embedding behind the Vector DB SPI and select the production embedding
  path separately from deterministic test behavior.

Step 2 - verify compatibility (`P3-52`):

- define representative legacy SIE query cases;
- compare component, terminology, graph, and vector results against expected
  behavior;
- record intentional differences caused by the metadata-first BoK contract.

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
| CNCF runtime | 0.4.13-SNAPSHOT |

Evidence:

- `project.yaml` is the source of CAR identity, Scala version, exact compile and
  test dependencies, descriptor metadata, and runtime compatibility. The exact
  CNCF build dependency is independent of the CNCF runtime minimum.
- `sbt show organization`, `name`, `version`, `scalaVersion`, and
  `libraryDependencies` resolved the `project.yaml` values, including Scala
  `3.3.8`, CAR `0.2.0-SNAPSHOT`, and CNCF `0.4.13-SNAPSHOT`.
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

Subphase 3.1 is complete. Phase 3 remains `IN_PROGRESS` at Subphase 3.2.

## Handoff

Phase 4 starts after the Phase 3 checklist closes. It will turn the verified
component reuse and terminology grounding scenarios into repeatable development
and demo surfaces without changing the Phase 3 knowledge contracts.
