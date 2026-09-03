# Phase 7: Downstream Packaged Runtime Verification

status=planned
planned_at=2026-09-03
predecessor=[Phase 6](phase-6.md)
strategy=[Semantic Integration Engine Development Strategy](../strategy/semantic-integration-engine-development-strategy.md)
checklist=[Phase 7 Checklist](phase-7-checklist.md)
consumes_handoff=qualified CNCF Phase 61.5.1 IC-07B closure

## Stage Status

- Current status: PLANNED
- Owner: Textus Semantic Integration Engine maintainers
- Update rule: Update this Phase and its checklist only from accepted
  packaged-runtime evidence, review evidence, or an explicit scope decision.
- Entry rule: Phase 6 remains closed and CNCF Phase 61.5.1 supplies only its
  accepted static/lightweight packaged-boundary evidence.

## Goal

Verify the bounded packaged runtime composition owned by the SIE CAR: current
SIE, BoK, and Scraper coordinates must resolve through the official runtime
bundle path, expose the selected Help/API surface, and execute one
representative SIE operation path without a source-classpath, generation, or
dependency-resolution fallback.

## Scope

- Freeze the exact CAR coordinates, runtime bundle, component descriptors, and
  component identities used for verification.
- Verify package and descriptor admission before a runtime attempt.
- Execute one bounded composition using SIE as the runtime owner and BoK and
  Scraper as component inputs.
- Verify the selected cross-CAR Help/API projection and a representative SIE
  status/query/explain path against the composed runtime.
- Record failures with their owning component; do not repair another CAR from
  this Phase unless a later explicit decision admits it.

## Non-Goals

- Broad Book, Paper, WebResource, Person, Organization, or textual-work
  profile verification; Textus BoK Phase 7.5 owns that work.
- Knowledge Editor list/detail/edit/lifecycle, Tag filtering, or local
  Knowledge materialization; Textus Knowledge Editor Phase 1 owns that work.
- A broad Docker, all-component, or release-readiness campaign. This Phase
  uses only a purpose-specific bounded composition.
- CNCF Phase 61.6 implementation or a change to its closure criteria.

## Work Groups

### P7-A: Runtime Admission Freeze

Record the exact CAR coordinates, bundle inputs, descriptors, and expected
component identities. Prove that the bundle admission path rejects source
checkout, runtime generation, and dependency fallback before the composition
is executed.

### P7-B: Bounded Composition Acceptance

Use the admitted SIE runtime with the selected BoK and Scraper CAR inputs.
Verify component identity, Help/API projection, and one representative SIE
operation path. The acceptance fixture must be low-cost and deterministic; it
must not require a broad multi-service test campaign.

### P7-C: Closure

Run the proportionate SIE executable specifications, normal CAR structural
validation, independent review, and a Phase release commit. Any component
defect is recorded for its owner instead of being hidden by an SIE workaround.

## Completion Conditions

Phase 7 closes only when every Phase 7 checklist item is checked, the bounded
composition proves the declared runtime invariants, and the recorded evidence
distinguishes accepted behavior from external work not admitted here.

## Handoff Source

- [CNCF Phase 61.5.1](../../../../dev2025/cloud-native-component-framework/docs/phase/phase-61.5.1.md),
  `P61.5.1-DP-04` through `P61.5.1-DP-06`.
- [Textus BoK Phase 7.5](../../../textus-bok/docs/phase/phase-7.5.md) and
  [Textus Knowledge Editor Phase 1](../../../textus-knowledge-editor/docs/phase/phase-1.md)
  are parallel component-owned tracks, not dependencies of this Phase.
