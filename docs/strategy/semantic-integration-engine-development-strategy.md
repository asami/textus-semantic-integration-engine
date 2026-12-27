status = active
scope = internal development strategy

# Semantic Integration Engine Development Strategy

## Purpose

- Provide a shared strategy for moving the former standalone Semantic
  Integration Engine into a Textus/CNCF CAR component.
- Keep phase boundaries explicit so CAR component work, provider integration,
  and verification work do not blur together.
- Record how generated Cozy/CAR surfaces and handwritten runtime work fit into
  one roadmap.
- Keep current execution state in `docs/phase/`; this strategy is a roadmap,
  not the progress ledger.

## Development Philosophy

- Component boundary first.
- Provider behavior outside the CML operation surface.
- Generated surface with handwritten reference runtime.
- Descriptor-driven provider binding.
- `SemanticRetrieval` depends on RDF DB and Vector DB SPI contracts, not on
  concrete databases.
- Fuseki and Chroma are provider implementations and must stay outside the CML
  operation surface.
- In-memory providers are maintained for connection tests, baseline runtime
  behavior, and provider contract coverage.
- MCP results carry source references, evidence, provenance, version, and
  freshness so generative AI can distinguish curated knowledge from inference.
- SIE is a knowledge-domain-neutral federation engine. Domain models and
  interpretation rules belong to components built on its generic contracts.
- `textus-bok` owns BoK terminology, CAR/SAR existence metadata, and BoK MCP
  semantics. It uses SIE federation services without accessing concrete RDF or
  Vector providers directly.
- `textus-cbd-support` owns detailed Component-Based Development catalog search,
  contract investigation, and usage guidance. BoK and CBD data must not be
  copied into SIE-owned domain state.
- SIE, `textus-bok`, and CBD Support own separate MCP tool sets. When they are
  main components of one SAR, CNCF projects those tool sets through the SAR's
  shared `/mcp` endpoint.
- CNCF MCP publication is deny-by-default and selected at service or operation
  granularity; CAR/SAR runtime configuration may narrow but not broaden it.
- Legacy SIE providers integrated in stages, not copied wholesale into the
  baseline.

## Strategic Role

This repository is the CAR implementation vehicle for the Textus Semantic
Integration Engine.

The original SIE was a standalone hybrid semantic-vector retrieval engine with
REST/MCP surfaces and concrete providers such as Fuseki, Chroma, and embedding
services. This repository reframes that capability as a CNCF component:

- CML defines the component boundary and operation surface.
- Cozy generates the component, entity, and operation scaffolding.
- Handwritten runtime code supplies executable behavior.
- Provider-specific graph, vector, embedding, and document-fetch behavior stays
  outside the CML contract and is introduced through later binding work.

The near-term goal is not to reproduce every legacy deployment concern at once.
The goal is to establish a stable CAR baseline, then incrementally reconnect the
legacy SIE provider capabilities through explicit phases.

## Phase Overview

### Phase 1: CAR Component Baseline

**Goal**
Establish the generated/handwritten CAR component baseline.

**Scope**
- CML component boundary and operation surface
- Cozy-generated component and entity surface
- handwritten `ComponentFactory` action-call bridge
- memory/lexical runtime for register, index, query, explain, rebuild, and
  status behavior
- test and CAR packaging verification
- README/docs alignment with the baseline state

**Non-goals**
- Fuseki, Chroma, OpenAI, or legacy provider integration
- descriptor-driven provider selection as the main runtime path
- REST/MCP endpoint parity with the former standalone service

**Status**
Done.

**Artifact**
- `docs/phase/phase-1.md`

### Phase 2: Provider SPI and Descriptor Binding

**Goal**
Introduce provider extension points and descriptor-driven runtime selection.

**Scope**
- RDF DB SPI for graph lookup, concept search, entity explanation, and provider
  health
- Vector DB SPI for collection management, document/chunk upsert, semantic
  search, rebuild behavior, and provider health
- Fuseki provider as the RDF DB implementation
- Chroma provider as the Vector DB implementation
- `InMemoryRdfDbProvider` and `InMemoryVectorDbProvider` for connection tests,
  baseline fallback behavior, and provider contract coverage
- `SemanticRetrieval` query, explain, and status behavior routed through the RDF
  DB and Vector DB SPI contracts
- descriptor binding rules for provider selection
- fallback to the Phase 1 memory/lexical runtime
- integration coverage for provider selection and missing-provider failures

**Non-goals**
- full legacy provider data-ingest and indexing parity
- carrying over the legacy `HtmlIndexer`, RDF ingest, Chroma ingest, or
  embedding pipeline as product behavior
- production deployment hardening

**Status**
Done.

**Artifact**
- `docs/phase/phase-2.md`

### Phase 3: BoK-Grounded Component Reuse via MCP

**Goal**
Use BoK-managed component and terminology knowledge to ground generative AI and
promote CAR/SAR reuse during program design.

**Scope**
- maintain the repaired `sbt-cozy`/Cozy CAR packaging bridge and verified
  `cozyBuildCAR` baseline
- keep project `build.sbt` small and move reusable CAR mechanics to the owning
  plugin, Cozy runtime, or generated descriptors
- keep CAR identity, Scala version, exact development dependencies, descriptor
  metadata, and runtime compatibility centralized in `project.yaml`
- distinguish the CNCF version used to compile/test the CAR from the CNCF
  runtime compatibility range required to execute it
- remain aligned with Cozy's CAR project scaffold contract rather than
  maintaining an SIE-specific build shape
- ingest explicit BoK CAR/SAR catalog, project, artifact, and release metadata
- project components, versions, capabilities, dependencies, and evidence into
  KnowledgeSpace through RDF DB and Vector DB SPI contracts
- expose typed MCP component existence search and exact reference lookup for
  handoff to `textus-cbd-support`
- keep detailed versions, runtime compatibility, capabilities, dependencies,
  operations, artifacts, manuals, and reuse guidance out of SIE MCP results
- expose MCP terminology search and explanation as evidence-bearing grounding
  context
- retain real Fuseki and Chroma behavior behind the Phase 2 provider boundary
- retain optional non-BoK HTML indexing as an explicit administration command,
  keep production embedding behind the Vector DB provider adapter, and
  explicitly decline standalone query API and response compatibility

**Non-goals**
- training or fine-tuning generative AI models
- autonomous dependency or source-code modification
- scraping rendered BoK HTML when explicit metadata is available
- wholesale copying of the former standalone SIE runtime into the CAR baseline
- product-facing demo polish

**Status**
Done.

**Artifact**
- `docs/phase/phase-3.md`
- `docs/phase/phase-3-checklist.md`

### Phase 4: Development/Demo Verification Surface

**Goal**
Make the CAR component easy to run, inspect, and verify in development and demo
environments.

**Scope**
- local scripts and documented verification flow
- repeatable demo data and query examples
- CAR packaging and runtime classpath checks
- operator-facing status and failure visibility

**Non-goals**
- production scaling policy
- broader Textus product integration

**Status**
Done.

**Artifact**
- `docs/phase/phase-4.md`
- `docs/phase/phase-4-checklist.md`

### Phase 4.5: Operational Smoke Trial

**Goal**
Use SIE with actual BoK knowledge and Codex during real component-design work so
Phase 5 priorities are based on sustained usage evidence.

**Scope**
- actual metadata-only BoK ingestion through the private administration route
- SIE and CBD Support as separate Codex MCP endpoints during the trial
- terminology grounding, CAR/SAR reference discovery, and detail handoff
- provider-backed sustained use, refresh, degradation, and recovery
- session evidence, severity classification, issue ownership, and disposition
- at least 14 auditable CNCF execution-calendar days and 20 accepted
  component-design sessions

**Non-goals**
- final multi-main-component SAR composition
- canonical ABI generation or production hardening
- public CAR publication

**Status**
Complete.

**Artifact**
- `docs/phase/phase-4.5.md`
- `docs/phase/phase-4.5-checklist.md`
- `docs/smoke/smoke-report.md`

### Phase 5: Product Integration and Runtime Hardening

**Goal**
Prepare the component for broader Textus integration and stable runtime use.

**Scope**
- product-level composition with related Textus components
- operational hardening for provider failures and degraded modes
- compatibility and migration guidance from standalone SIE deployments
- canonical full-surface CAR ABI generation and released-manifest baseline
  lifecycle, without duplicating the CML contract by hand
- release-readiness validation

**Non-goals**
- exploratory provider experiments not promoted from earlier phases

**Status**
Complete. Public CAR publication is deferred to the post-Phase-5 release track;
it requires released compatible prerequisites, a non-SNAPSHOT SIE version, and
a retained first-release ABI baseline before a new publish-readiness assessment.

**Artifact**
- `docs/phase/phase-5.md`
- `docs/phase/phase-5-checklist.md`

### Phase 6: Knowledge Federation Boundary and BoK Extraction

**Goal**
Establish SIE as a knowledge-domain-neutral federation engine and move BoK
terminology and CAR/SAR existence knowledge into a new `textus-bok` CAR.

**Scope**
- define a generic SIE federation contract above the RDF DB and Vector DB SPI
- remove BoK domain models, ingestion, retrieval, and MCP operations from SIE
- scaffold and implement the `textus-bok` CAR with Cozy
- preserve BoK term and component-reference behavior through executable specs
- compose SIE, `textus-bok`, and `textus-cbd-support` through a representative
  SAR and migrate `cncf-bok-*` skills to the BoK-owned MCP surface
- remove the old SIE BoK surface only after parity and consumer migration

**Non-goals**
- public CAR publication or normalization of deferred release prerequisites
- redesign of the established provider SPI and provider hardening behavior
- moving CBD detail or usage guidance into `textus-bok`
- a permanent SIE-to-`textus-bok` compatibility dependency

**Status**
Complete. The generic SIE contract, independent `textus-bok` CAR, old/new
parity proof, SIE BoK extraction, representative four-component SAR, and
`cncf-bok-*` skill migration are verified. Public CAR publication and released
ABI baselines remain deferred to the later release track.

**Artifact**
- `docs/phase/phase-6.md`
- `docs/phase/phase-6-checklist.md`

### Phase 7: Downstream Packaged Runtime Verification

**Goal**
Verify the bounded packaged runtime composition that SIE owns as a top-level
CAR consumer, without turning component-owned acceptance into a broad
ecosystem smoke campaign.

**Scope**
- consume the accepted CNCF Phase 61.5.1 static/lightweight boundary as input;
- validate current-coordinate packaged SIE, BoK, and Scraper composition through
  the official launcher/runtime bundle path;
- prove the selected cross-CAR Help/API and representative SIE operation path;
- retain executable evidence that source classpaths, runtime generation, and
  dependency-resolution fallbacks are not used by the admitted packaged path.

**Non-goals**
- broad profile verification owned by Textus BoK Phase 7.5;
- Knowledge Editor list/detail/edit or local-Knowledge behavior owned by its
  Phase 1;
- an open-ended Docker or all-component integration campaign;
- CNCF Phase 61.6 implementation.

**Status**
Planned. This is a distinct, bounded verification track and does not reopen
Phase 6 or delay unrelated release work.

**Artifact**
- `docs/phase/phase-7.md`
- `docs/phase/phase-7-checklist.md`

### Phase 8: IdeaSpace Construction and Search

**Goal**
Join the Ideas that their owners pass to SIE into one versioned IdeaSpace and
make it searchable, so that `textus-fact-lens` can build its FactSpace.

**Scope**
- receive Ideas for terms from `textus-bok`, and for Information and declared
  Entities from CNCF;
- match across sources, version the joined result and provide snapshots;
- search by meaning and connect RDF information to derive new Facts, with
  derived content kept apart from recorded content;
- propose candidates for the meaning of Information, for a person to decide on;
- implement the IdeaSpace SPI that CNCF defines.

**Non-goals**
- using the Rule Engine, or holding a FactSpace or a FactScene;
- per-user permission decisions;
- a dependency on `textus-bok`.

**Status**
Planned. It waits for CNCF Phase 114 Stage 3. It does not depend on Phase 7 and
does not change the current priority.

**Artifact**
- `docs/phase/phase-8.md`
- `docs/phase/phase-8-checklist.md`
- `docs/notes/idea-space.md`

## Current Priority

Phase 6 is complete. SIE's BoK-specific surface has been removed after parity
and consumer migration, and `textus-bok` owns BoK terminology, CAR/SAR
existence metadata, ingestion rules, and BoK MCP operations. The representative
SAR exposes 12 CBD Support reads, four BoK reads, and three generic SIE reads
through the standard port `18006`; `cncf-bok-terms` and
`cncf-bok-components` use the BoK-owned endpoint. The current priority is the
separate release track for public CAR publication, released ABI baselines, and
non-SNAPSHOT prerequisites. Phase 7 is planned as the separate bounded
downstream packaged-runtime verification track; it begins only by explicit
invocation. No later implementation phase is active.

Phase 44 integration follow-up (Jul. 20, 2026): Textus SIE validates optional
runtime-owned Fuseki and Chroma-compatible services through CNCF's managed
service-container runtime. External endpoints remain the default. Provider
images, readiness, and named persistence are declared by SIE, while Compose,
dataset initialization, embedding policy, and provider behavior remain outside
CNCF core. See
[`managed-service-provider-runtime.md`](../design/managed-service-provider-runtime.md).

Phase 4: Development/Demo Verification Surface, Phase 4.5: Operational Smoke
Trial, and Phase 5: Product Integration and Runtime Hardening are complete.
Phase 5 closes with public CAR publication explicitly deferred to a later
release track. Canonical Cozy
model-to-ABI generation, full service/type/field/dependency surfaces,
byte-equivalent sbt-cozy/CAR transport, non-skeletal current ABI lint, and
qualifier-aware released-baseline comparison all have executable evidence. The
representative SAR now loads SIE and `textus-cbd-support` as distinct main
components while preserving their knowledge ownership, completing `P5-20`.
Shared `/mcp` tool identities are stable, lexically ordered, and protected by
deterministic fail-closed collision handling. The four-profile representative
SAR matrix also proves that service/operation and CAR/SAR configuration only
narrows publication while 13 non-public administration, ingestion, rebuild,
import, and legacy-facade operations remain denied, completing `P5-21` and
`P5-22`. The representative SAR now also executes the complete design handoff:
SIE grounds the term and proves an exact existence-only CAR reference, then CBD
Support resolves catalog detail, operation metadata, and attributable usage
guidance, completing `P5-23`. SIE search and exact-lookup responses are now
checked against the reference handoff field allowlist, while a separate
one-main-component CBD Support SAR proves exact detail and attributable usage
without an SIE CAR, SIE route, or copied SIE storage. This completes `P5-24`
and Subphase 5.2. Subphase 5.3 now has bounded provider resilience, availability,
dataset ownership, provider security, retrieval/chunk/capacity/rebuild limits,
and production embedding compatibility (`P5-30` through `P5-33` and `P5-35`).
`P5-34` now has SIE provider/retrieval structured-event and bounded-metric
bindings. Subphase 5.4 is complete through operation disposition, provider
dataset rebuild, source-owned administration, operator migration dry-run, and
the explicit absence of standalone query-response compatibility (`P5-40`
through `P5-44`). The Phase 5 dependency/runtime audit (`P5-50`) records the
current development SNAPSHOT and released-artifact prerequisites. The final
readiness assessment is recorded, while public publication remains a deferred
release-track responsibility rather than a Phase 5 completion condition.

Phase 1 through Phase 4 are complete. The repeatable Phase 4 development and
demo surfaces build on the following established contracts:

- the repository has been generated as a Cozy CAR project
- the CML operation surface exists
- the handwritten runtime is now provider-bound
- the test suite and CAR packaging pass with `sbt-cozy 0.1.14` and Cozy CLI
  `0.2.25`
- RDF DB and Vector DB SPI contracts exist
- in-memory provider contracts preserve the local baseline
- Fuseki and Chroma providers execute HTTP-shaped behavior
- BoK glossary ingestion and KnowledgeNode projection exist

Subphase 3.1 through Subphase 3.7 are complete. Cozy advertises explicit
component publication resources; SIE normalizes their CAR/SAR metadata,
materializes structured component knowledge, and replaces source-owned RDF and
Vector datasets without HTML or archive inspection. SIE exposes typed,
evidence-bearing MCP component existence references for handoff to
`textus-cbd-support`. BoK glossary terms are published as a separate
source-owned dataset and exposed through MCP search and explanation with
curated statements separated from inferred candidates and explicit ambiguity,
conflict, insufficient-evidence, and no-match states.
Legacy provider disposition is closed: optional non-BoK HTML indexing is an
explicit administration command, default BoK ingestion remains metadata-only,
production embedding belongs to the Vector DB provider adapter, and standalone
query compatibility is not provided. Public MCP JSON-RPC scenarios verify both
component existence and terminology grounding, and the final Phase 3 build
passes all 76 tests and produces the CAR.

The Phase 1 through Phase 3 runtime scopes are closed and should not be expanded
outside their recorded boundaries.

Subphase 4.1 and the deterministic fixture outcomes `P4-10` and `P4-11` are
complete.
Project-backed CNCF runtime metadata and unrelated Web scaffold residue are
closed as historical SIE-local drift, and component specs now consume one
metadata-only BoK demo source containing grounded terminology and CAR/SAR
existence records. A live operator probe consumes the same source and verifies
the four terminology result classes through public MCP. The local lifecycle
command now owns in-memory server startup, readiness, probing, and cleanup. The
probe verifies terminology grounding plus CAR/SAR existence references without
exposing CBD usage detail. KS-14 stores-only verification now reuses that typed
probe and owns its current project server lifecycle without the legacy MCP
facade. Unavailable external-provider status is verified through the typed MCP
operation while the complete runtime remains responsive. Provider-mode BoK
ingestion is also verified to leave rendered HTML dormant until the explicit
`KnowledgeStoreAdmin.indexHtmlSite` command runs. CAR descriptor, generated ABI,
main JAR, runtime compatibility, and resolved CNCF/Scala versions are now
checked against `project.yaml` by one automated verifier. The active Phase 4
full-stack path now resolves the exact SNAPSHOT CAR from the local warehouse,
runs it with the project-verified CNCF runtime classpath, and executes the shared
MCP probe with deterministic provider and container cleanup. Canonical
normalized Help and Manual routes, root OpenAPI JSON, and JSON-RPC MCP tool
discovery are now verified in the same packaged lifecycle. The skeletal
generated ABI cannot serve as a meaningful source baseline, so canonical
full-surface ABI generation and released baseline retention are recorded as a
concrete Phase 5 responsibility. The README first-success path and three-mode
boundary are now complete. Detailed KS-14 typed MCP operations, prerequisites,
expected outputs, cleanup ownership, and provider diagnostics are also aligned.
Shell syntax checks and the focused fixture/MCP contract suite are complete.
Fresh local in-memory, stores-only, and packaged-CAR full-stack workflows now
pass with their success markers and owned-resource cleanup verified. The final
`sbt --batch test cozyBuildCAR` run passed all 76 tests and rebuilt the CAR;
normal CAR lint completed without failures and retained only the documented
Phase 5 ABI-manifest handoff warning. Every Phase 4 checklist item is complete,
so Phase 4 is closed.

Phase 4.5 now owns actual-use validation with real BoK metadata and Codex. It
keeps SIE and CBD Support on separate MCP endpoints during the trial, preserves
metadata-only ingestion as the default, and records every accepted or failed
component-design session. Phase 5 begins only after the minimum duration and
coverage are met, no unresolved critical finding remains, and every remaining
finding is assigned to the Phase 5 checklist or an explicit backlog.
