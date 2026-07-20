# Phase 6: Knowledge Federation Boundary and BoK Extraction

Stage Status:
- Current status: IN_PROGRESS
- Owner: Textus SIE and Textus BoK maintainers
- Current step: Implement the canonical generic SIE component surface for
  `P6-10` through `P6-14`.
- Update rule: Update this block when the active subphase changes, an item in
  `phase-6-checklist.md` changes, or verification evidence is recorded.
- Closure basis: This phase is CLOSED only when every item in
  `phase-6-checklist.md` is checked and final cross-repository validation and
  review evidence is recorded here.

## Purpose

Make SIE a knowledge-domain-neutral federation engine and create
`textus-bok` as the component that owns BoK terminology and CAR/SAR existence
knowledge.

The stable ownership and migration decisions are defined in
[`knowledge-federation-bok-boundary.md`](../design/knowledge-federation-bok-boundary.md).
The provider-neutral behavior required between domain components and SIE is
defined in
[`federation-component-contract.md`](../spec/federation-component-contract.md).
This document records only Phase 6 execution state and evidence.

## Repository Scope

- `textus-semantic-integration-engine`: generic contract, runtime, SIE MCP
  migration, and phase ledger.
- `/Users/asami/src/dev2026/textus-bok`: new Cozy CAR, BoK behavior, MCP,
  fixtures, and documentation.
- `textus-cbd-support`: integration evidence only unless the three-component
  handoff requires a change.
- representative SAR, Codex setup, and `cncf-bok-*` skills: consumer migration
  after the BoK MCP surface is executable.

Public publication and Phase 5 release prerequisites remain deferred to the
later release track.

## Work State

### Subphase 6.1: Boundary and Contract Freeze

Checklist: `P6-01` through `P6-06`.

The ownership inventory, dependency direction, provider-neutral contract, and
HtmlIndexer disposition are recorded. This subphase is complete when every
item in that range is checked.

### Subphase 6.2: Generic SIE Surface

Checklist: `P6-10` through `P6-15`.

Implement and verify the generic CML/ABI, runtime path, non-BoK fixture,
provider-backed behavior, and final generic MCP allowlist.

### Subphase 6.3: textus-bok CAR Baseline

Checklist: `P6-20` through `P6-25`.

Scaffold the new CAR with Cozy, implement BoK-owned models and behavior against
the SIE component contract, and migrate executable specifications and
documentation.

### Subphase 6.4: BoK MCP Migration

Checklist: `P6-30` through `P6-35`.

Expose the four BoK tools from `textus-bok`, prove parity, migrate consumers,
and then remove the old BoK surface from SIE.

### Subphase 6.5: SAR, Skills, and CBD Handoff

Checklist: `P6-40` through `P6-44`.

Verify the three-component SAR and move `cncf-bok-terms` and
`cncf-bok-components` to the BoK-owned MCP endpoint.

### Subphase 6.6: Closure

Checklist: `P6-50` through `P6-55`.

Run complete cross-repository specifications, CAR builds, lint, runtime modes,
SAR workflow, documentation reconciliation, final review, and commit audit.

## Validation Required for Closure

- focused and complete executable specifications in every changed repository;
- `sbt --batch test cozyBuildCAR` and normal CAR lint for both CARs;
- generic in-memory and required provider-backed SIE workflows;
- metadata-only BoK ingestion and all BoK MCP result classes;
- representative SAR composition with SIE, `textus-bok`, and CBD Support;
- skill and Codex consumer checks;
- `git diff --check` and final `cncf-review` without actionable findings.

## Evidence

Phase entry recorded on 2026-07-21 JST:

- Phase 5 is closed at commit `b55ed0f`; public CAR publication is deferred.
- SIE was clean at Phase 6 entry.
- Inventory confirmed generic retrieval/provider behavior and BoK-specific CML,
  runtime, MCP, fixture, script, and documentation behavior in SIE.
- `/Users/asami/src/dev2026/textus-bok` did not exist at entry.
- No explicit human-confirmation gate is defined for Phase 6.

Boundary correction recorded on 2026-07-21 JST:

- Stable ownership, dependency, MCP, HtmlIndexer, and migration decisions moved
  from this phase ledger to the design document after `cncf-review` identified
  a document-lifecycle violation.
- Provider-neutral source identity, replacement, document/assertion, evidence,
  provenance, inspection, removal, retrieval, status, failure, provider
  isolation, and executable-evidence behavior moved to the specification.
- Existing `KnowledgeStoreAdmin.indexHtmlSite`, `HtmlSiteIndexer`,
  `HtmlSiteIndexerSpec`, and provider administration specifications confirm the
  optional HTML path is source-agnostic, explicit, non-MCP, and independent of
  default metadata-only BoK ingestion.
