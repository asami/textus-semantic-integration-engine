# SIE Promotion Proposal Shape v1

Date: 2026-06-28
Status: journal
Scope: SIE / CNCF KnowledgeSpace / InformationSpace / TKE review flow

## Context

An RdfDerivedKnowledgeNode is a runtime KnowledgeSpace object. It can be useful
for search and explanation before CNCF manages it as Defined Information.

Promotion is the process of turning an RdfDerivedKnowledgeNode result into a
reviewable Defined Information candidate. Promotion must not directly mutate
InformationSpace during search. It produces a review proposal for TKE/CNCF.

The v1 proposal source is a `KnowledgeFrame`, not a bare `KnowledgeNode`.
The frame preserves the focus node, surrounding nodes, relationships, facts,
evidence, and provenance needed for review.

## Proposal Shape

The v1 promotion proposal has this minimum shape:

```text
PromotionProposal
  sourceFrameId
  focusNodeId
  proposedInformationKind
  proposedFields
  proposedLinks
  proposedRdfLinks
  evidenceRefs
  provenanceRefs
  issues
```

`sourceFrameId`
: The `KnowledgeFrame` that produced the proposal.

`focusNodeId`
: The RdfDerivedKnowledgeNode or other focus node being proposed as Defined
  Information.

`proposedInformationKind`
: The intended Information kind, such as Book, Person, Organization, Textual
  Work, Textual Edition, glossary-backed concept, or another InformationSpace
  kind selected by the mapping profile.

`proposedFields`
: Field candidates derived from the focus node, facts, relationships, and
  evidence.

`proposedLinks`
: Information Link candidates derived from frame relationships and surrounding
  nodes.

`proposedRdfLinks`
: RDF link candidates derived from RDF node identity, correspondences,
  sameAs/exactMatch/closeMatch/source-alignment facts, and source graph
  evidence.

`evidenceRefs`
: References to `KnowledgeEvidence` values that support the proposed fields,
  links, and RDF links.

`provenanceRefs`
: References to `KnowledgeProvenance` values that explain provider lookup,
  RDF search, construction rule, source graph, query, and generation history.

`issues`
: Review issues such as ambiguity, conflict, missing required fields,
  split-required, merge-required, low confidence, or unsupported kind.

## Mapping to InformationSpace Candidates

Promotion maps the KnowledgeFrame content into reviewable InformationSpace
candidates.

Mapping rules:

- `KnowledgeNode.presentation`
  - title, name, label, description, alias, localized title, or summary field
    candidates;
- `KnowledgeNode.identity.externalIdentifiers`
  - identifier candidates such as ISBN, DOI, Wikidata ID, OpenLibrary ID,
    DBpedia URI, NDL ID, provider ID, or source-local ID;
- `KnowledgeNode.identity.rdfNode`
  - primary RDF link candidate when the mapping profile treats it as a
    proposed RDF anchor;
- `KnowledgeNode.structure.correspondences`
  - RDF link candidates such as same resource, same concept, exact match,
    close match, alias, or source alignment;
- `KnowledgeNode.semantics.semanticTypes`
  - kind, type, classification, or semantic-type candidates;
- `KnowledgeNode.structure.classifications`
  - classification candidates;
- `KnowledgeRelationship`
  - Information Link candidates such as authorship, publisher, part-whole,
    citation, broader/narrower, related, and classification links;
- `KnowledgeFact`
  - field candidates, RDF link candidates, classification candidates, or review
    issue facts depending on predicate and mapping profile;
- `KnowledgeEvidence` and `KnowledgeProvenance`
  - review evidence, source display, construction trace, and confidence context.

Stable review UI should show the proposed field or link together with its
evidence and provenance. Raw RDF graphs and provider payloads should remain
referenced, not inlined into the proposal.

## Proposal States

The v1 proposal states are:

- `proposed`;
- `needs-review`;
- `accepted`;
- `rejected`;
- `split-required`;
- `merge-required`.

State meanings:

- `proposed`: created as a review candidate but not yet reviewed;
- `needs-review`: requires human or policy review because of ambiguity,
  conflict, missing required fields, low confidence, or mixed curated backing;
- `accepted`: review accepted the proposal for InformationSpace creation or
  update;
- `rejected`: review rejected the proposal;
- `split-required`: the frame appears to contain multiple Information targets;
- `merge-required`: the proposal appears to overlap existing Information and
  should be merged or linked instead of creating a new Information.

No Defined Information is created or updated until the proposal reaches
`accepted`.

## Ambiguity and Conflict

Promotion proposals may be created from frames that contain ambiguity or
conflict facts, but those proposals should default to `needs-review`.

Examples:

- `ambiguousBacking` should usually produce `needs-review` or
  `merge-required`;
- `mixedCuratedBacking` should usually produce `needs-review`;
- strong evidence that one frame contains multiple separable targets should
  produce `split-required`;
- conflict between curated values and RDF/provider facts should be shown as an
  issue and should not silently overwrite curated values.

The proposal should preserve the underlying generated facts, evidence, and
provenance so TKE/CNCF review can explain why the issue exists.

## Non-Goals

v1 does not define:

- concrete HTTP or form API shape;
- TKE UI layout;
- batch promotion;
- automatic split or merge rules;
- persistence format;
- exact domain-specific mapping for every Information kind.

Those belong to later implementation slices.
