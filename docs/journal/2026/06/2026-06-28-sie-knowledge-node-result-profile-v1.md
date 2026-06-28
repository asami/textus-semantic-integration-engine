# SIE KnowledgeNode Result Profile v1

Date: 2026-06-28
Status: journal
Scope: SIE / CNCF KnowledgeSpace / RDF search / BoK KnowledgeSource

## Context

SIE search should not return a bare `KnowledgeNode` as the whole result shape.
A search result has a focused runtime subject, surrounding explanation nodes,
relationships, facts, evidence, and provenance. CNCF already has a runtime
container for that shape: `KnowledgeFrame`.

The v1 result profile therefore uses:

```text
KnowledgeFrame(kind = retrieval-result, origin.route = sie-retrieval)
  -> focus KnowledgeNode values
  -> surrounding KnowledgeNode values
  -> KnowledgeRelationship values
  -> KnowledgeFact values
  -> KnowledgeEvidence values
  -> KnowledgeProvenance values
```

The node-level profiles below are profiles over the existing CNCF
`KnowledgeNode` object model. They do not introduce a separate SIE node model.

## Result Envelope

SIE search returns a `KnowledgeFrame` as the result envelope.

The frame should use:

- `kind = retrieval-result`;
- `origin.route = sie-retrieval`;
- `focusNodeIds` for matched or constructed primary result nodes;
- `nodeIds` for focus nodes and surrounding explanation nodes;
- `relationshipIds` for Information, glossary, RDF, or provider-derived edges;
- `factIds` for accepted or candidate statements;
- `evidenceIds` for concrete supporting source statements, source fragments,
  source documents, resolver results, or RDF graph references;
- `provenanceIds` for provider, operation, query, construction profile, and
  generation history;
- `sourceRefs` for coarse source endpoints such as an InformationSpace source,
  BoK site, RDF graph, provider dataset, or source document.

`KnowledgeFrame` is the unit for retrieval response, explanation, and bounded
1.5+ hop context. `KnowledgeNode` is the unit for an individual runtime
knowledge subject.

## Node Profile Principles

All SIE KnowledgeNode profiles follow these principles:

- stable identity, display, semantic type, structural projection, source
  reference, and binding data go into the existing delegated `KnowledgeNode`
  sections;
- graph edges go into `KnowledgeRelationship`;
- statement-like values go into `KnowledgeFact`;
- concrete support goes into `KnowledgeEvidence`;
- generation and source-process history goes into `KnowledgeProvenance`;
- raw RDF graphs, raw provider payloads, and unbounded source bodies are not
  embedded in the node or frame;
- `KnowledgeNodeId`, RDF URI, Information ID, glossary term ID, provider ID,
  ISBN, Wikidata URI, OpenLibrary ID, and application Entity ID stay distinct.

`KnowledgeNode.attributes` is reserved for temporary profile-specific values
that do not yet have a stable delegated field, relationship, or fact shape.

## Information-Backed KnowledgeNode

An Information-backed KnowledgeNode is used when SIE can match a retrieval
result to Defined Information in CNCF InformationSpace.

Profile shape:

- `sources.sourceRefs.primarySource`
  - `KnowledgeSourceRef(kind = "information", value = InformationId, uri =
    local Information URI when available)`;
- `identity.rdfNode`
  - confirmed local SIE RDF node, or selected RDF identity only when the
    mapping profile explicitly chooses it;
- `identity.externalIdentifiers`
  - ISBN, DOI, Wikidata, DBpedia, OpenLibrary, NDL, provider-local IDs, and
    other source identifiers;
- `presentation`
  - curated Information values first;
- `semantics`
  - semantic types and lifecycle inferred from confirmed Information and
    reviewed projection profile;
- `structure`
  - convenience projection from confirmed relationships, classifications,
    part-whole links, correspondences, and Information links;
- `bindings`
  - CNCF Entity or Tag bindings when the Information is connected to domain
    objects or tag spaces.

RDF and provider values can enrich an Information-backed node, but they should
not silently overwrite curated Information values. They should become
supplementary `KnowledgeFact`, `KnowledgeRelationship`, `KnowledgeEvidence`,
and `KnowledgeProvenance` values in the result frame.

If one RDF result matches multiple Information records, SIE should not choose
silently. The frame should expose ambiguous backing as conflict evidence,
candidate facts, or an explicit ambiguity projection until a later profile
defines the exact API shape.

## GlossaryTerm-Backed KnowledgeNode

A GlossaryTerm-backed KnowledgeNode is used when SIE can match a result to a
curated glossary or BoK term.

Profile shape:

- `sources.sourceRefs.primarySource`
  - `KnowledgeSourceRef(kind = "glossary-term", value = termId, uri = term URI
    when available)`;
- `sources.sourceRefs.sourceDocuments`
  - BoK site or local BoK source metadata such as
    `KnowledgeSourceRef(kind = "bok-site", value = source id, uri = site base
    URL)`;
- `identity.rdfNode`
  - term primary RDF URI when the term metadata explicitly selects it as the
    RDF node identity;
- `identity.externalIdentifiers`
  - term-local identifier, RDF URI, external IDs, and source-specific IDs;
- `presentation`
  - term label, aliases, definition, descriptions, and localized labels;
- `semantics`
  - RDF types, term category, scheme membership, and term role metadata;
- `structure`
  - broader, narrower, related, exact match, close match, same resource,
    same concept, and alias projections when the glossary/RDF profile classifies
    them.

Glossary and BoK term metadata are curated KnowledgeSpace backing sources, not
TKE-managed Information by default. A term-backed node may be a focus node or a
surrounding explanation node in the same result frame.

## RdfDerivedKnowledgeNode

An RdfDerivedKnowledgeNode is used when no curated Information or glossary term
backing source matches the retrieval result.

Profile shape:

- `sources.sourceRefs.primarySource`
  - RDF graph, provider dataset, source document, or BoK RDF resource;
- `identity.rdfNode`
  - source RDF subject;
- `identity.externalIdentifiers`
  - provider IDs, URIs, and source-local IDs extracted by the construction
    profile;
- `presentation`
  - RDF labels, names, descriptions, and profile-selected display text;
- `semantics`
  - RDF types and profile-derived semantic types;
- `structure`
  - classified RDF correspondences, classifications, hierarchy, and part-whole
    projections;
- `sources`
  - evidence and provenance links to the graph, statement set, provider result,
    construction rule, and query;
- `attributes`
  - only temporary extension values until the RDF-to-KnowledgeNode profile
    promotes them to delegated sections, relationships, or facts.

An RdfDerivedKnowledgeNode is a KnowledgeSpace runtime object. It is not
registered into InformationSpace during search. If needed, it can become input
to a later promotion proposal that maps node sections, relationships, facts,
evidence, and provenance into InformationSpace fields or candidates.

## Evidence and Provenance

`KnowledgeEvidence` and `KnowledgeProvenance` have separate roles.

`KnowledgeEvidence` records the concrete support for a node projection, fact,
or relationship:

- RDF statement or named graph reference;
- source fragment;
- provider response summary;
- resolver candidate;
- glossary term metadata field;
- source document or source chunk reference.

`KnowledgeProvenance` records how the knowledge was obtained or generated:

- provider or operation name;
- query or retrieval route;
- construction rule or profile;
- import, resolver, or RDF search process;
- generation owner, timestamp, and confidence where available.

For example:

```text
KnowledgeFact
  predicate = "publicationDate"
  value = "2018-03"

KnowledgeEvidence
  source = openBD response
  summary = raw publication date field was 2018-03

KnowledgeProvenance
  origin = provider-lookup
  generatedBy = provider:openbd.book.isbn.lookup
```

Evidence answers "what supports this claim". Provenance answers "where did
this result come from and how was it generated".

## Remaining Open Issues

The v1 profile fixes the result envelope and the three node profile directions.
It does not yet fix every construction detail.

Remaining issues:

- exact RDF node to Information matching rules;
- RDF node to glossary term matching rules;
- ambiguous backing representation;
- exact conflict representation between curated values and RDF/provider values;
- promotion proposal shape from RdfDerivedKnowledgeNode to Defined Information;
- BoK site resource reader implementation;
- domain-specific RDF predicate classification profiles beyond the initial book
  mapping driver.
