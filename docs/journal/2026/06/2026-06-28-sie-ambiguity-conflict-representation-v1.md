# SIE Ambiguity and Conflict Representation v1

Date: 2026-06-28
Status: journal
Scope: SIE / CNCF KnowledgeSpace / RDF search / Information backing / glossary backing

## Context

SIE search may find more than one possible curated backing source for the same
RDF/provider result. It may also find RDF/provider facts that contradict
curated Information or glossary term data.

The v1 policy is to avoid silent resolution. SIE should keep the search result
KnowledgeNode-centered and express ambiguity or conflict inside the existing
CNCF `KnowledgeFrame` result envelope.

This document defines the v1 representation using existing CNCF models only.
It does not add a new runtime model or API.

## Target Cases

The v1 representation covers these cases:

- one RDF node matches multiple Information records;
- one RDF node matches multiple glossary or BoK terms;
- an Information-backed KnowledgeNode has RDF/provider facts that contradict
  curated Information values;
- a result matches both Information and glossary term backing sources;
- multiple RDF/provider candidates propose incompatible labels, types,
  correspondences, or source alignments.

None of these cases should be resolved by silently choosing one candidate.

## Representation

Ambiguity and conflict details are represented as generated facts in the
result `KnowledgeFrame`.

Use:

```text
KnowledgeFact(kind = generated)
```

with one of these v1 predicate names:

- `ambiguousBacking`
- `backingConflict`
- `valueConflict`
- `mixedCuratedBacking`

The fact `value` contains a short human-readable summary. Structured details
remain connected through `evidenceIds`, `provenanceId`, and the candidate
nodes, relationships, and facts in the same frame.

`KnowledgeFrame.attributes` may carry display and routing summaries only:

- `ambiguityCount`
- `conflictCount`
- `highestSeverity`

These frame attributes are summaries. They are not the canonical conflict
details.

## Evidence and Provenance

Each ambiguity/conflict fact should be backed by evidence and provenance.

Evidence records concrete support:

- matched Information references;
- matched glossary term references;
- RDF statements or named graph references;
- provider candidate records;
- resolver results;
- source fragment or source document references.

Provenance records how the ambiguity or conflict was produced:

- matching operation;
- provider lookup;
- RDF search query;
- construction profile;
- resolver or rule name;
- generation owner and confidence where available.

This keeps the result auditable without inlining raw provider payloads or raw
RDF graph bodies into the node or frame.

## Priority Policy

Information-backed KnowledgeNode values are managed curated source projections.
GlossaryTerm-backed KnowledgeNode values are curated terminology source
projections. RDF/provider values are supplementary, candidate, or evidential
unless a later review flow promotes or confirms them.

The v1 priority policy is:

- Information-backed values take priority for Information-owned fields;
- GlossaryTerm-backed values take priority for term-owned labels, definitions,
  and term metadata;
- RDF/provider data supplements curated backing sources through facts,
  relationships, evidence, and provenance;
- contradictions become `valueConflict` facts;
- multiple curated backing candidates become `ambiguousBacking` or
  `mixedCuratedBacking` facts;
- SIE search does not mutate InformationSpace or glossary/BoK source data.

When a result matches both Information and glossary term backing sources, v1
does not force a merge. The frame should retain both candidate nodes or backing
references and add a `mixedCuratedBacking` fact.

## Predicate Meanings

`ambiguousBacking`
: A retrieval result has multiple possible backing sources of the same curated
  source family, such as multiple Information records or multiple glossary
  terms.

`backingConflict`
: Candidate backing sources disagree about which curated source should own or
  represent the runtime node.

`valueConflict`
: A curated value and a provider/RDF-derived value disagree, or multiple
  provider/RDF candidates disagree on a value.

`mixedCuratedBacking`
: A retrieval result matches different curated source families, such as both
  Information and glossary term metadata, and v1 does not yet define an
  automatic merge rule.

## Examples

Multiple Information records:

```text
KnowledgeFact(
  kind = generated,
  predicate = "ambiguousBacking",
  value = "RDF node matched 2 Information records"
)
```

Curated title conflict:

```text
KnowledgeFact(
  kind = generated,
  predicate = "valueConflict",
  value = "Information title differs from RDF label"
)
```

Information and glossary match:

```text
KnowledgeFact(
  kind = generated,
  predicate = "mixedCuratedBacking",
  value = "Result matched Information and glossary term backing sources"
)
```

In all examples, `evidenceIds` should point to candidate match evidence and
`provenanceId` should point to the SIE matching or construction provenance.

## Remaining Open Issues

The v1 representation fixes the model placement for ambiguity and conflict.
It intentionally leaves these follow-up decisions open:

- severity vocabulary;
- UI projection and sorting;
- MCP JSON projection;
- automatic resolution rules;
- exact structured candidate payload shape;
- promotion proposal handling for conflicted RdfDerivedKnowledgeNode values.
