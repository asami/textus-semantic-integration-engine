# Phase 4.5: Operational Smoke Trial

Stage Status:
- Current status: IN_PROGRESS
- Current step: Configure the actual BoK source and connect the SIE and CBD
  Support MCP endpoints to Codex (`P45-10` through `P45-13`).
- Owner: Textus Semantic Integration Engine maintainers
- Update rule: Update this block when the active smoke step changes, when an
  item in `phase-4.5-checklist.md` changes, or when smoke evidence is added.
- Closure basis: This phase is DONE only when every item in
  `phase-4.5-checklist.md` is checked and the final smoke report records the
  required duration, session coverage, issue disposition, and regression
  evidence.

## Purpose

Use SIE in real component-design work before Phase 5 changes its product or
runtime contracts. Phase 4 proved controlled verification scenarios; Phase 4.5
must reveal whether generative AI can select and use the MCP tools effectively
with actual BoK knowledge over sustained operation.

The trial evaluates:

- terminology grounding during program and component design;
- CAR/SAR existence discovery and evidence quality;
- handoff from SIE references to `textus-cbd-support` detail;
- MCP tool names, descriptions, arguments, and response size;
- ambiguity, candidate, conflict, insufficient-evidence, and no-match behavior;
- provider-backed refresh, failure, recovery, and routine operating cost.

## Entry Baseline

Phase 4 is DONE with:

- an external-service-free in-memory lifecycle;
- a Fuseki/Chroma stores-only lifecycle;
- a packaged-CAR full-stack lifecycle;
- exactly seven read-only public SIE MCP operations;
- private ingestion, provider administration, and HtmlIndexer operations;
- 76 passing tests and a generated CAR.

Phase 4 remains closed. Smoke findings create Phase 4.5 fixes or Phase 5
candidates; they do not rewrite the Phase 4 ledger.

## Operating Shape

### Normal Trial Mode

- Run SIE with Fuseki and the Chroma-compatible Vector provider.
- Ingest actual BoK machine-readable metadata through the private
  administration route.
- Keep metadata-only ingestion as the default.
- Connect SIE `/mcp` to Codex for terminology and component-existence knowledge.
- Connect `textus-cbd-support` as a separate MCP server for component details.
- Do not treat the separate endpoints as proof of final multi-component SAR
  composition; that remains Phase 5 scope.

### Diagnostic Mode

- Use the in-memory lifecycle to isolate provider-independent behavior.
- Use the Phase 4 deterministic fixture to distinguish code regressions from
  actual BoK data-quality problems.
- Run packaged-CAR mode when validating a packaging, classpath, Help, OpenAPI,
  or MCP projection issue.

## Required Usage Scenarios

Each session must exercise a real component-design task, not only a synthetic
health query. The accumulated trial must include:

- terminology lookup from a design requirement;
- exact and candidate CAR discovery;
- SAR discovery;
- exact component reference lookup;
- SIE-to-CBD Support detail handoff;
- ambiguous terminology;
- unknown terminology and component no-match;
- BoK refresh followed by observable result replacement;
- provider degradation and recovery;
- explicit HtmlIndexer use when rendered non-BoK HTML is intentionally needed.

## Session Protocol

For each session, record:

1. the design request and expected knowledge need;
2. the MCP server and tool selected by Codex;
3. the relevant request and response summary;
4. evidence links and whether they were usable;
5. the component or terminology decision made;
6. latency or operational failure observations;
7. any issue and its owning repository;
8. whether the session is accepted, accepted with debt, or failed.

Use `docs/smoke/smoke-session-template.md`. Aggregate results in
`docs/smoke/smoke-report.md`.

## Issue Policy

Smoke findings are classified as:

- `P0`: knowledge corruption, unsafe mutation exposure, or unusable service;
- `P1`: repeated wrong tool selection, false authoritative knowledge, or a
  normal workflow blocker;
- `P2`: ranking, description, response-size, latency, or recovery defect with a
  usable workaround;
- `P3`: documentation, diagnostics, or low-impact usability debt.

Small fixes to existing behavior may be made during Phase 4.5. Public CML
expansion, SIE/CBD ownership changes, new provider experiments, and broad
runtime architecture changes must be recorded as Phase 5 candidates instead.
Every accepted fix must rerun its focused check and the applicable Phase 4
lifecycle.

## Duration and Coverage

The trial closes only after both thresholds are met:

- at least 14 calendar days from the first accepted smoke session;
- at least 20 accepted component-design sessions.

Terminology, CAR discovery, SAR discovery, ambiguity, and no-match must each be
observed in at least three accepted sessions. At least one provider degradation
and recovery exercise and one BoK refresh exercise must also pass.

## Non-Goals

- Final multi-main-component SAR composition.
- Canonical full-surface ABI generation.
- Production retry, credential, scaling, or monitoring policy.
- Standalone SIE migration guarantees.
- Public CAR publication.

These remain Phase 5 responsibilities after the smoke findings are classified.

## Phase 5 Gate

Phase 5 implementation starts only when:

- every Phase 4.5 checklist item is checked;
- no unresolved `P0` or `P1` finding remains;
- every remaining finding has an owner and Phase 5 or backlog destination;
- the final smoke report identifies confirmed product priorities;
- Phase 5 checklist wording has been reconciled with those findings.

## Planning Evidence

Planning evidence recorded on 2026-07-14 JST:

- Phase 4 is DONE and its worktree was clean at closure.
- The trial purpose, operating modes, session protocol, issue policy, duration,
  coverage, and Phase 5 gate are recorded here.
- Session and aggregate report ledgers are available under `docs/smoke/`.
- Actual BoK setup, Codex MCP connection, and usage sessions remain open in
  `phase-4.5-checklist.md`.
