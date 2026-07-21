# Phase 6 Checklist

This checklist is the authoritative state ledger for Phase 6: Knowledge
Federation Boundary and BoK Extraction.

State meanings:

- `[x]`: completed or decided and supported by recorded evidence.
- `[ ]`: open within Phase 6 scope.

No checklist item is removed after introduction. Items may be consolidated only
when the replacement item retains the original identifier and closure meaning.

Closure condition:

- every item below is `[x]`;
- final cross-repository implementation, executable specification, CAR build,
  lint, runtime, SAR, skill, documentation, and review evidence is recorded in
  `phase-6.md`;
- deferred public publication remains explicitly owned by the later release
  track and is not represented as completed Phase 6 work.

## Boundary and Entry

- [x] `P6-01` Purpose, repository scope, ownership, dependency direction,
  compatibility order, non-goals, validation, and closure basis are recorded in
  the Phase 6 phase, design, and specification documents according to document
  lifecycle rules.
- [x] `P6-02` Existing generic and BoK-specific SIE CML, runtime, MCP,
  specification, fixture, script, and documentation surfaces are inventoried
  sufficiently to define the extraction boundary.
- [x] `P6-03` SIE owns generic knowledge federation, `textus-bok` owns BoK
  terminology and CAR/SAR existence knowledge, and `textus-cbd-support` owns
  detailed CBD investigation and usage guidance.
- [x] `P6-04` Dependency direction forbids SIE depending on `textus-bok` and
  forbids `textus-bok` accessing concrete Fuseki/Chroma providers directly.
- [x] `P6-05` A provider-neutral component contract for source identity,
  dataset replacement, document/assertion publication, retrieval, evidence,
  provenance, and status is specified before broad code movement.
- [x] `P6-06` The current HtmlIndexer boundary is verified as source-agnostic
  SIE administration behavior or moved to its correct owner without coupling
  default BoK ingestion to rendered HTML.

## Generic SIE Federation Surface

- [x] `P6-10` The generic component contract is represented in canonical CML
  and generated CAR ABI without exposing concrete provider SPI types.
- [x] `P6-11` SIE runtime executes generic publication and retrieval through the
  new component boundary while preserving provider selection and lifecycle.
- [x] `P6-12` Generic evidence, provenance, freshness, score, source identity,
  replacement, and degraded-status semantics have executable specifications.
- [x] `P6-13` A non-BoK fixture passes index, query, explain, rebuild, and status
  behavior in the in-memory mode.
- [x] `P6-14` The same generic contract is verified in the required
  provider-backed mode without leaking Fuseki/Chroma behavior into CML.
- [ ] `P6-15` SIE's final MCP-ready surface contains only the approved generic
  read operations, while administration and mutation remain denied. This final
  gate closes only after `P6-34` consumer migration and `P6-35` SIE extraction.

## textus-bok CAR Baseline

- [x] `P6-20` `/Users/asami/src/dev2026/textus-bok` is scaffolded with Cozy as
  an independent CAR using canonical `project.yaml`, CML, generated sources,
  documentation, and executable-specification layout.
- [x] `P6-21` `textus-bok` defines the BoK terminology, component-existence,
  evidence, source, request, and response models it owns.
- [ ] `P6-22` BoK metadata is read through the CNCF resource DSL and normalized
  without direct filesystem/network access or rendered HTML scraping.
- [ ] `P6-23` BoK datasets are published and replaced through the generic SIE
  component contract rather than concrete provider APIs.
- [ ] `P6-24` Existing exact, candidate, ambiguity, conflict,
  insufficient-evidence, no-match, source replacement, and stale-removal
  behaviors are preserved by executable specifications.
- [ ] `P6-25` `textus-bok` has operator and developer documentation for source
  ingestion, provider-independent behavior, MCP use, and CBD handoff.

## BoK MCP Migration

- [ ] `P6-30` `textus-bok` publishes `searchTerms` and `explainTerm` as typed,
  evidence-bearing MCP-ready operations.
- [ ] `P6-31` `textus-bok` publishes `searchComponentReferences` and
  `getComponentReference` with existence-only results.
- [ ] `P6-32` BoK ingestion, administration, and mutation operations cannot be
  exposed through MCP by CAR or SAR configuration.
- [ ] `P6-33` A temporary migration SAR proves old and new operation parity with
  deterministic, collision-free tool identities.
- [ ] `P6-34` Supported scripts, fixtures, Codex configuration, and consumers
  use `textus-bok` before the SIE BoK operations are removed.
- [ ] `P6-35` BoK operations, CML types, runtime state, fixtures, and active
  behavioral specifications are removed from SIE without removing historical
  phase evidence.

## SAR, Skills, and CBD Handoff

- [ ] `P6-40` A representative SAR loads SIE, `textus-bok`, and
  `textus-cbd-support` as distinct main components with separate knowledge
  ownership.
- [ ] `P6-41` Shared `/mcp` discovery preserves stable identities,
  deny-by-default publication, configuration narrowing, and fail-closed
  collision handling.
- [ ] `P6-42` `cncf-bok-terms` uses the `textus-bok` MCP operations and returns
  evidence-bearing terminology grounding.
- [ ] `P6-43` `cncf-bok-components` uses `textus-bok` for existence discovery
  and hands exact identities to CBD Support for detail and usage guidance.
- [ ] `P6-44` The complete BoK-to-CBD component-development workflow passes
  without storing BoK domain state in SIE or CBD detail in `textus-bok`.

## Closure

- [ ] `P6-50` Focused and complete executable specifications pass in every
  changed Phase 6 repository.
- [ ] `P6-51` `sbt --batch test cozyBuildCAR` and normal CAR lint pass for SIE
  and `textus-bok` with recorded counts, artifacts, and warnings.
- [ ] `P6-52` Generic in-memory, required provider-backed, metadata-only BoK,
  MCP, and representative SAR workflows pass from current artifacts.
- [ ] `P6-53` Strategy, phase, checklist, design/specification, README, operator
  guidance, skills, and generated public surfaces agree with implemented
  ownership.
- [ ] `P6-54` Final `cncf-review` has no actionable finding and all Phase 6
  repositories have validated commits with no unexplained phase work dirty.
- [ ] `P6-55` Final evidence records commands, dates, test counts, artifacts,
  commits, residual warnings, and deferred release-track publication before the
  phase is marked CLOSED.
