# Phase 4.5 Checklist

This checklist is the authoritative state ledger for Phase 4.5: Operational
Smoke Trial.

State meanings:

- `[x]`: completed and supported by evidence.
- `[ ]`: open within Phase 4.5 scope.

No checklist item is removed after introduction. Consolidation must retain the
original identifier in the replacement item.

Closure condition:

- every item below is `[x]`;
- the first accepted session and final accepted provider-backed operational
  evidence prove at least 14 CNCF execution-calendar days, with wall-clock and
  virtual dates both recorded when an advancing offset clock is used;
- at least 20 accepted design sessions satisfy the scenario coverage;
- no unresolved `P0` or `P1` finding remains;
- final focused, three-mode, test, and CAR-lint evidence is recorded in
  `phase-4.5.md` and `docs/smoke/smoke-report.md`.

## Planning and Entry Baseline

- [x] `P45-01` Purpose, operating modes, issue policy, duration, coverage, and
  closure basis are recorded in `phase-4.5.md`.
- [x] `P45-02` Phase 4 remains DONE and supplies the immutable regression
  baseline for the trial.
- [x] `P45-03` Session and aggregate smoke-report ledgers exist under
  `docs/smoke/`.
- [x] `P45-04` Phase 5 implementation is explicitly gated by this checklist and
  final finding disposition.

## Trial Setup

- [x] `P45-10` An actual BoK machine-readable source is configured and ingested
  through the private administration route with metadata-only default behavior.
- [x] `P45-11` Codex can list and call the exact seven SIE read-only MCP tools
  through the selected trial endpoint.
- [x] `P45-12` Codex can use `textus-cbd-support` as a separate MCP endpoint and
  complete a reference-to-detail handoff without reading SIE internal storage.
- [x] `P45-13` Trial configuration, credentials, source locations, ports, and
  cleanup ownership are documented without committing secrets.

## Sustained Use

- [x] `P45-20` Accepted component-design and provider-backed operational
  evidence spans at least 14 CNCF execution-calendar days, with virtual and
  wall-clock dates separately auditable.
- [x] `P45-21` At least 20 real component-design sessions are accepted.
- [x] `P45-22` Terminology, CAR, SAR, ambiguity, and no-match each have at least
  three accepted observations.
- [x] `P45-23` Normal provider-backed operation and in-memory diagnostic
  isolation are both demonstrated.
- [x] `P45-24` One provider degradation and recovery exercise preserves runtime
  availability and restores ready status.
- [x] `P45-25` One actual BoK refresh replaces source-owned knowledge without
  stale or duplicate results.
- [x] `P45-26` Optional HtmlIndexer use remains explicit and default BoK
  ingestion performs no rendered-HTML fetch.

## Usability and Finding Disposition

- [x] `P45-30` Codex selects suitable terminology and component-reference tools
  for representative design requests without relying on administration tools.
- [x] `P45-31` Accepted responses retain evidence, provenance, and explicit
  uncertainty without fabricated authoritative knowledge.
- [x] `P45-32` Every failed or debt-bearing session records severity, owning
  repository, reproduction evidence, and disposition.
- [x] `P45-33` No unresolved `P0` or `P1` finding remains, and five consecutive
  CNCF execution business days complete without a new `P0` or `P1` finding.
- [x] `P45-34` Remaining findings are assigned to Phase 5 checklist items or an
  explicit backlog destination without changing the SIE/CBD ownership split by
  accident.

## Closure

- [x] `P45-40` All Phase 4 focused checks and local, stores-only, and
  packaged-CAR lifecycles pass after the last accepted smoke fix.
- [x] `P45-41` Final `sbt test cozyBuildCAR` and normal CAR lint pass with
  command, date, count, artifact, and residual-warning evidence.
- [x] `P45-42` `docs/smoke/smoke-report.md` summarizes session counts, scenario
  coverage, quality outcomes, operational observations, and issue disposition.
- [x] `P45-43` Phase 5 plan and checklist are reconciled with the final smoke
  report, and the Phase 5 entry gate is explicitly accepted.
