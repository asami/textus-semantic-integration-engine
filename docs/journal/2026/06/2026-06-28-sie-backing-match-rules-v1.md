# SIE Backing Match Rules v1

Date: 2026-06-28
Status: journal
Scope: SIE / CNCF KnowledgeSpace / InformationSpace / glossary metadata / RDF search

## Context

SIE search receives RDF/provider results and must decide whether each runtime
result should be projected as:

- Information-backed KnowledgeNode;
- GlossaryTerm-backed KnowledgeNode;
- RdfDerivedKnowledgeNode.

The v1 policy is conservative. SIE must not turn an unreviewed candidate match
into confirmed backing. Confirmation comes from InformationSpace review,
glossary/BoK metadata, or an explicit source policy.

## Match States

Backing matches use three states.

`confirmed`
: InformationSpace or glossary/BoK metadata has confirmed an RDF identity,
  correspondence, exact match, same resource, same concept, or source alignment
  that is strong enough to back the runtime KnowledgeNode.

`candidate`
: A resolver, label match, external identifier, `closeMatch`, provider-local
  ID, search result, or source heuristic proposes a possible backing source,
  but it has not been confirmed.

`rejected`
: Review, glossary metadata, InformationSpace state, resolver decision, or
  source policy has denied the proposed backing.

Match reason must remain auditable through `KnowledgeEvidence` and
`KnowledgeProvenance`. The matching state itself is not enough.

## Information Matching

Information matching applies when an RDF/provider result can be connected to
Defined Information in CNCF InformationSpace.

Rules:

- one confirmed Information match:
  - return an Information-backed KnowledgeNode;
  - use `KnowledgeSourceRef(kind = "information", value = InformationId)` as
    the primary backing source;
  - attach match reason evidence and matching provenance to the frame.
- multiple confirmed Information matches:
  - do not choose silently;
  - return a `KnowledgeFrame` with an `ambiguousBacking` generated fact;
  - keep candidate Information references and match evidence in the frame.
- no confirmed match, but one or more candidate matches:
  - return an RdfDerivedKnowledgeNode;
  - preserve candidate backing evidence in the frame;
  - do not mutate InformationSpace or mark the candidate as accepted.
- rejected matches only:
  - do not back the KnowledgeNode with Information;
  - retain rejected match evidence only when it helps explain why no backing
    was selected.

Candidate evidence may include RDF subject URI, selected RDF link candidate,
sameAs/exactMatch/closeMatch claim, external identifier match, label match,
resolver suggestion, provider URI, or source-local ID.

## GlossaryTerm Matching

GlossaryTerm matching applies when an RDF/provider result can be connected to a
curated glossary or BoK term.

Rules:

- one confirmed glossary term match:
  - return a GlossaryTerm-backed KnowledgeNode;
  - use `KnowledgeSourceRef(kind = "glossary-term", value = termId)` as the
    primary backing source;
  - attach BoK site or local glossary source references as source documents.
- multiple confirmed glossary term matches:
  - do not choose silently;
  - return a `KnowledgeFrame` with an `ambiguousBacking` generated fact.
- no confirmed match, but one or more candidate matches:
  - return an RdfDerivedKnowledgeNode;
  - keep candidate term evidence in the frame.
- rejected matches only:
  - do not back the KnowledgeNode with a glossary term.

Candidate evidence may include `primaryRdfUri`, `sameAs`, `exactMatch`,
`closeMatch`, `broader`, `narrower`, `related`, term label match, alias match,
definition match, source metadata, or BoK manifest resource provenance.

## Mixed Curated Backing

A result may have both a confirmed Information match and a confirmed glossary
term match. v1 does not automatically merge these curated source families.

Rules:

- keep both curated backing candidates visible in the frame;
- add a `KnowledgeFact(kind = generated, predicate = "mixedCuratedBacking")`;
- use evidence and provenance to explain both matches;
- leave automatic merge, precedence, or promotion policy to a later profile.

This preserves the distinction between InformationSpace-managed Information and
term-managed glossary/BoK metadata.

## Rejected and Candidate Handling

Rejected matches must not be resurrected as candidates unless the source policy
or review state changes.

Candidate matches must not become backing sources only because they have high
similarity, exact label equality, or a resolver suggestion. Those signals may
create evidence and candidate facts, but they do not create confirmed backing
by themselves.

SIE search does not mutate InformationSpace or glossary/BoK source metadata.
It only projects the current match state into a KnowledgeFrame.

## Remaining Open Issues

The v1 rules fix how match states drive backing selection. They intentionally
leave these follow-up decisions open:

- automatic resolution rules;
- score and threshold vocabulary;
- UI projection;
- MCP JSON projection;
- domain-specific match profiles;
- how candidate backing evidence should be displayed in TKE or other review
  tools.
