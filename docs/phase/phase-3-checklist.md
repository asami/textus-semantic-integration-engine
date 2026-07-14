# Phase 3 Checklist

This checklist is the authoritative state ledger for Phase 3: BoK-Grounded
Component Reuse via MCP.

Closure condition:

- every item below is `[x]`;
- final `sbt test cozyBuildCAR` evidence is recorded in `phase-3.md`;
- the resulting CAR is loadable and both MCP outcome scenarios pass.

## Existing Implementation Evidence

- [x] `P3-01` RDF DB and Vector DB SPI contracts route semantic runtime
  behavior through provider boundaries.
- [x] `P3-02` In-memory, Fuseki, and Chroma providers have executable contract
  coverage, including HTTP-shaped Fuseki and Chroma behavior.
- [x] `P3-03` BoK KnowledgeSource ingestion reads an explicit manifest or the
  current Cozy glossary fallback and projects terms into KnowledgeNodes,
  KnowledgeFrames, evidence, and provenance.
- [x] `P3-04` KnowledgeStoreAdmin and MCP expose tested BoK glossary ingestion.
- [x] `P3-05` Phase 3 purpose, work procedure, current blockers, and closure
  basis are recorded in `phase-3.md` and the strategy points to this ledger.

## Build and Packaging Baseline

- [x] `P3-10` The supported `sbt-cozy`, Cozy CLI, Scala, and CNCF compatibility
  matrix is recorded with one verified combination.
- [x] `P3-11` `cozyBuildCAR` no longer fails with `Missing --save`, and a
  regression test covers the sbt bridge package output argument.
- [x] `P3-12` `project.yaml` owns CAR identity, Scala version, direct build
  dependencies, descriptor metadata, and runtime compatibility; `build.sbt`
  only projects that metadata into SBT and selects project-specific Cozy
  behavior.
- [x] `P3-13` The exact CNCF development dependency and the CNCF runtime
  compatibility contract are represented by separate `project.yaml` fields;
  no dependency version is sourced from the runtime minimum.
- [x] `P3-14` The simplified build preserves generated source reuse, normal CAR
  class-scan discovery, runtime metadata, and expected CAR contents.
- [x] `P3-15` `project.yaml` supplies the component identity, Scala package,
  component class name, and component version required by CAR descriptor
  validation.
- [x] `P3-16` No invalid ServiceLoader metadata is emitted, normal CAR
  class-scan discovery succeeds, and standard `publish` / `publishLocal`
  delegate to Cozy CAR publication tasks.
- [x] `P3-17` Cozy `init component` and `car-sbt-project` generate the same
  `project.yaml` metadata-ownership contract for `car` and `car-sar` layouts.
- [x] `P3-18` Mandatory CAR lint recognizes `project.yaml` development
  dependencies and `sbt-cozy` standard publication wiring without obsolete
  static `build.sbt` failures.

## BoK Component Metadata Contract

- [x] `P3-20` An explicit BoK resource contract identifies CAR/SAR catalog,
  canonical project, repository artifact, and release metadata without HTML
  scraping.
- [x] `P3-21` A normalized component profile covers identity, CAR/SAR kind,
  versions, runtime compatibility, capabilities, dependencies, references,
  freshness, evidence, provenance, and warnings.
- [x] `P3-22` Component metadata readers accept valid Cozy publication
  fixtures, preserve optional-data warnings, and fail malformed required
  identities deterministically.
- [x] `P3-23` CAR/SAR components, versions, capabilities, dependencies, and
  artifacts are materialized as structured KnowledgeSpace objects with source
  evidence.
- [x] `P3-24` Component structure is published through RDF DB SPI and searchable
  component text/capabilities are published through Vector DB SPI.
- [x] `P3-25` Component ingestion is idempotent and has observable refresh,
  replacement, and removal behavior.

## MCP Component Reuse

- [x] `P3-30` MCP publishes `sie.searchComponents`, `sie.getComponent`, and
  `sie.recommendComponents` with stable input and output contracts.
- [x] `P3-31` Component results include identity, kind, versions, compatibility,
  capabilities, dependencies, match rationale, source references, evidence,
  provenance, and warnings.
- [x] `P3-32` Component recommendation distinguishes exact and candidate
  matches, returns explicit no-match results, and never fabricates unavailable
  components or versions.

## MCP Terminology Grounding

- [x] `P3-40` Current Cozy glossary terms can be ingested and projected as
  GlossaryTerm-backed KnowledgeNodes with evidence and provenance.
- [x] `P3-41` MCP publishes `sie.searchTerms` and `sie.explainTerm` with stable
  input and output contracts.
- [x] `P3-42` Terminology responses contain compact curated grounding context,
  aliases, relationships, source links, evidence, provenance, and freshness.
- [x] `P3-43` Terminology retrieval distinguishes curated statements,
  inference, ambiguity, conflict, insufficient evidence, and no-match states.

## Legacy Provider Disposition

- [x] `P3-50` The legacy `HtmlIndexer` capability is retained as the explicit
  non-BoK `KnowledgeStoreAdmin.indexHtmlSite` command; default BoK ingestion
  remains metadata-first and does not fetch rendered pages.
- [x] `P3-51` Production embedding behavior is selected and remains behind the
  Vector DB SPI while deterministic in-memory behavior remains testable.
- [x] `P3-52` Legacy query API and response compatibility are explicitly not
  provided; the generated CML services and MCP tools are the canonical CAR
  contracts.

## Verification and Closure

- [x] `P3-60` An MCP scenario ingests CAR and SAR fixtures and returns reusable
  component candidates with version, rationale, and evidence.
- [ ] `P3-61` An MCP scenario ingests BoK terms and returns evidence-bearing
  term search and explanation results, including ambiguity and no-match cases.
- [x] `P3-62` Unit, provider contract, component, and required external-provider
  integration tests pass.
- [x] `P3-63` Final `sbt test cozyBuildCAR` succeeds, CAR contents and runtime
  loading are verified, and evidence is recorded in `phase-3.md`.

## CBD Support Boundary Migration

- [x] `P3-70` The independent `textus-cbd-support` CAR owns component catalog
  versions, runtime compatibility, dependencies, operations, artifacts,
  manuals, examples, and usage guidance.
- [x] `P3-71` SIE component discovery returns the shared evidence-bearing
  `ComponentReference` and omits detailed CBD fields.
- [x] `P3-72` Typed read-only BoK term and component-reference operations are
  declared in CML and selected through CNCF operation-level MCP readiness.
- [x] `P3-73` Source registration, indexing, rebuild, provider administration,
  and the legacy MCP facade remain unavailable through CNCF `/mcp`.
- [x] `P3-74` The former detailed `sie.searchComponents`, `sie.getComponent`,
  and `sie.recommendComponents` tools are not advertised by the compatibility
  facade.
- [x] `P3-75` Representative MCP projection proves SIE knowledge/reference
  tools and CBD detailed component tools are separately visible.
