# Phase 7 Checklist: Downstream Packaged Runtime Verification

status=planned
phase=[Phase 7](phase-7.md)
predecessor=[Phase 6 Checklist](phase-6-checklist.md)

## Stage Status

- Current status: PLANNED
- Owner: Textus Semantic Integration Engine maintainers
- Update rule: Check an item only from the stated executable or review evidence.

## P7-A: Runtime Admission Freeze

- [ ] Record the exact SIE, BoK, Scraper, launcher/runtime-bundle, descriptor,
  and component-identity inputs.
- [ ] Prove the packaged admission path does not use a source checkout,
  runtime generation, or dependency-resolution fallback.
- [ ] Define one deterministic, low-cost composition fixture and its expected
  Help/API and operation results.

## P7-B: Bounded Composition Acceptance

- [ ] Admit the exact packaged CAR and descriptor inputs before execution.
- [ ] Prove the selected SIE, BoK, and Scraper component identities resolve in
  the bounded composition.
- [ ] Verify the selected Help/API projection and representative SIE
  status/query/explain behavior from the admitted runtime.
- [ ] Record any failure for the owning CAR without adding an SIE-side
  workaround outside this Phase.

## P7-C: Closure

- [ ] Run the proportionate SIE executable specifications and normal CAR
  structural validation.
- [ ] Reconcile Phase, checklist, operator guidance, and accepted evidence.
- [ ] Complete independent review, any required bounded repair/re-review, and
  the Phase release commit.
