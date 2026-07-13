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
- [x] `P3-12` `build.sbt` contains only project identity, direct dependencies,
  and project-specific plugin settings; reusable CAR mechanics are owned by
  `sbt-cozy`, Cozy, or generated descriptors.
- [x] `P3-13` Version and runtime compatibility values have an explicit source
  of truth and are not duplicated by project-local lookup code.
- [x] `P3-14` The simplified build preserves generated source reuse, normal CAR
  class-scan discovery, runtime metadata, and expected CAR contents.
- [x] `P3-15` `project.yaml` supplies the component identity, Scala package,
  component class name, and component version required by CAR descriptor
  validation.
- [x] `P3-16` No invalid ServiceLoader metadata is emitted, normal CAR
  class-scan discovery succeeds, and standard `publish` / `publishLocal`
  delegate to Cozy CAR publication tasks.

## BoK Component Metadata Contract

- [ ] `P3-20` An explicit BoK resource contract identifies CAR/SAR catalog,
  canonical project, repository artifact, and release metadata without HTML
  scraping.
- [ ] `P3-21` A normalized component profile covers identity, CAR/SAR kind,
  versions, runtime compatibility, capabilities, dependencies, references,
  freshness, evidence, provenance, and warnings.
- [ ] `P3-22` Component metadata readers accept valid Cozy publication
  fixtures, preserve optional-data warnings, and fail malformed required
  identities deterministically.
- [ ] `P3-23` CAR/SAR components, versions, capabilities, dependencies, and
  artifacts are materialized as structured KnowledgeSpace objects with source
  evidence.
- [ ] `P3-24` Component structure is published through RDF DB SPI and searchable
  component text/capabilities are published through Vector DB SPI.
- [ ] `P3-25` Component ingestion is idempotent and has observable refresh,
  replacement, and removal behavior.

## MCP Component Reuse

- [ ] `P3-30` MCP publishes `sie.searchComponents`, `sie.getComponent`, and
  `sie.recommendComponents` with stable input and output contracts.
- [ ] `P3-31` Component results include identity, kind, versions, compatibility,
  capabilities, dependencies, match rationale, source references, evidence,
  provenance, and warnings.
- [ ] `P3-32` Component recommendation distinguishes exact and candidate
  matches, returns explicit no-match results, and never fabricates unavailable
  components or versions.

## MCP Terminology Grounding

- [x] `P3-40` Current Cozy glossary terms can be ingested and projected as
  GlossaryTerm-backed KnowledgeNodes with evidence and provenance.
- [ ] `P3-41` MCP publishes `sie.searchTerms` and `sie.explainTerm` with stable
  input and output contracts.
- [ ] `P3-42` Terminology responses contain compact curated grounding context,
  aliases, relationships, source links, evidence, provenance, and freshness.
- [ ] `P3-43` Terminology retrieval distinguishes curated statements,
  inference, ambiguity, conflict, insufficient evidence, and no-match states.

## Legacy Provider Disposition

- [ ] `P3-50` The legacy `HtmlIndexer` responsibility is explicitly retained
  as a non-BoK provider or retired; BoK ingestion remains metadata-first.
- [ ] `P3-51` Production embedding behavior is selected and remains behind the
  Vector DB SPI while deterministic in-memory behavior remains testable.
- [ ] `P3-52` Representative legacy SIE query cases pass or have documented,
  intentional differences under the BoK metadata-first model.

## Verification and Closure

- [ ] `P3-60` An MCP scenario ingests CAR and SAR fixtures and returns reusable
  component candidates with version, rationale, and evidence.
- [ ] `P3-61` An MCP scenario ingests BoK terms and returns evidence-bearing
  term search and explanation results, including ambiguity and no-match cases.
- [ ] `P3-62` Unit, provider contract, component, and required external-provider
  integration tests pass.
- [ ] `P3-63` Final `sbt test cozyBuildCAR` succeeds, CAR contents and runtime
  loading are verified, and evidence is recorded in `phase-3.md`.
