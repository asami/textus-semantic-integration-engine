# Phase 8 Checklist: IdeaSpace Construction and Search

status=planned
phase=[Phase 8](phase-8.md)

## Stage Status

- Current status: PLANNED
- Owner: Textus Semantic Integration Engine maintainers
- Update rule: Check an item only from the stated accepted specification,
  executable evidence or review evidence.

## P8-A: Specification

- [ ] The owner accepts the SPI operations, results and failures in CNCF
  P114-11, reviewed from the SIE side.
- [ ] Handover specified: unit, version, update, withdrawal, repetition and
  rejection of an invalid set.
- [ ] The state of an Idea before and after approval of its meaning specified, with the
  default of a search and a snapshot, as accepted in CNCF P114-11.h.
- [ ] Proposals of a meaning for Information specified: input, grounds, outcome, and the
  caller.
- [ ] Matching specified, including which evidence confirms a match and when it
  stays a candidate.
- [ ] Version, snapshot, retention and failure behavior specified.
- [ ] The form of RDF derivation decided: part of search, or a separate
  operation. The reasoner and its placement are decided with a reason.
- [ ] Relation to federation datasets, the current Information publication route
  and the CNCF `KnowledgeSpace` decided.
- [ ] Callers that may receive derived content specified.

## P8-B: Receiving and Joining

- [ ] Ideas from two owners are accepted and joined; the same version passed
  twice changes nothing.
- [ ] A withdrawal removes the Idea and every match that depends on it.
- [ ] A confirmed match and a candidate are distinguishable, and each source
  identifier is preserved.
- [ ] A proposal of a meaning names its source versions and grounds, reports ambiguous and
  unknown results, and changes no Idea.
- [ ] A failed or partial build leaves the previous complete version in use, and
  the status reports the failure.

## P8-C: Search and RDF Derivation

- [ ] A snapshot names its version and does not change when a new version
  appears.
- [ ] A search follows a type hierarchy and a relation, and returns recorded and
  derived content separately.
- [ ] A derived result names its premises and the version of the definitions.
- [ ] A search without a stated choice uses approved Ideas only. When others are included,
  each result returns its state, and a derived result with such a premise is not approved.
- [ ] A premise that fails the given criteria yields no derived result.
- [ ] The public MCP `query` and `explain` return no derived content.
- [ ] The RDF and Vector indexes can be rebuilt from one version.

## P8-D: SPI Provider and Handoff

- [ ] The CNCF contract tests pass against the SIE provider.
- [ ] No `textus-bok`, Fuseki, Chroma or reasoner type appears in the contract.
- [ ] No call to the Rule Engine exists in SIE.
- [ ] The released capability and its limits are handed to `textus-fact-lens`.

## P8-E: Closure

- [ ] SIE executable specifications and CAR validation pass.
- [ ] Boundary design, federation contract and strategy agree with the result.
- [ ] Independent review finds no remaining blocker.
