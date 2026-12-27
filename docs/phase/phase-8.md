# Phase 8: IdeaSpace Construction and Search

status=planned
planned_at=2026-12-25
strategy=[Semantic Integration Engine Development Strategy](../strategy/semantic-integration-engine-development-strategy.md)
checklist=[Phase 8 Checklist](phase-8-checklist.md)
notes=[IdeaSpace in SIE](../notes/idea-space.md)
depends_on=CNCF Phase 114 Stage 3 (planned in [goldenport-cncf PR 8](https://github.com/asami/goldenport-cncf/pull/8))

## Stage Status

- Current status: PLANNED
- Owner: Textus Semantic Integration Engine maintainers
- Update rule: Update this Phase and its checklist only from accepted
  specifications, executable evidence, review evidence, or an explicit scope
  decision.
- Entry rule: P8-A may start as design work together with CNCF P114-11.
  P8-B and later start only after the owner accepts P114-11 and the P8-A
  specification, and CNCF P114-12 supplies the SPI and its contract tests.

Phase 7 is neither a prerequisite nor changed by this Phase. Its packaged
runtime verification keeps its own scope and closure. This plan does not change
the release track named in the strategy as the current priority.

## Goal

Join the Ideas that their owners pass to SIE into one versioned IdeaSpace, and
make it searchable, including the derivation of new Facts from connected RDF
information, so that `textus-fact-lens` can build its FactSpace.

## Scope

- Receive versioned Ideas for terms, Information and declared Entities.
- Match Ideas across sources without losing their source identity.
- Manage complete versions of the IdeaSpace and provide immutable snapshots.
- Translate Ideas to RDF, and keep the RDF and Vector stores as rebuildable
  indexes.
- Search by meaning, connect RDF information, and return derived content apart
  from recorded content, with its premises.
- Propose candidates for the meaning of Information, for a person to decide on.
- Implement the CNCF IdeaSpace SPI and pass its contract tests.

## Non-Goals

- Using the Rule Engine, or holding a FactSpace or a FactScene.
- Per-user permission decisions, and new public MCP operations for derived
  content.
- Making Ideas from BoK sources, Information or Entities. Their owners do this.
- Editing Ideas in SIE.
- Materials and Candidates, which are not Ideas.
- A dependency on `textus-bok`, or BoK types in the SIE contract.
- Changes to the CNCF Knowledge types. P114-13 owns them.

## Work Groups

### P8-A: Specification

Settle the handover, matching, versioning, snapshot, search and derivation with
P114-11. Record the relation to `KnowledgeFederation` datasets, to
`InformationKnowledgeEngineProvider` and to the CNCF `KnowledgeSpace`. Update
the boundary design and the federation contract only after acceptance.

### P8-B: Receiving and Joining

Accept Ideas from more than one owner, match them, and expose complete versions
only.

### P8-C: Search and RDF Derivation

Provide the snapshot and the search by meaning, with recorded and derived
content separated.

### P8-D: SPI Provider and Handoff

Implement the CNCF SPI, pass its contract tests, and hand the released
capability to `textus-fact-lens`.

### P8-E: Closure

Run the SIE executable specifications and normal CAR validation, reconcile the
documents, and complete an independent review.

## Completion Conditions

Phase 8 closes only when every checklist item is checked. Acceptance of the
FactSpace and the FactScene stays with `textus-fact-lens`.

## Related Plans

- CNCF Phase 114 Stage 3: P114-11 (SPI), P114-12 (contract tests), P114-13
  (Knowledge representation, Information and Entity handover), P114-14 (handoff).
- CNCF Phase 114.2 tries Apache Jena behind SIE for RDF entailment as a
  demonstrator. Its findings are input to P8-A; its closure is not required.
- `textus-bok` Phase 11 passes the Ideas for terms.
- `textus-fact-lens` Phase 1 consumes the snapshot and the search.
