# KnowledgeNode-Centered SIE Runtime Approach

Date: 2026-06-28
Status: journal
Scope: SIE / CNCF InformationSpace / CNCF KnowledgeSpace / TKE / RDF / Vector index

## Context

This journal entry records the revised SIE approach after separating the
InformationSpace and KnowledgeSpace responsibilities.

The current direction is:

- TKE and InformationSpace are Information-centered.
- SIE and KnowledgeSpace are KnowledgeNode-centered.

SIE should not treat `Information` as its primary runtime result shape.
Instead, SIE projects RDF, vector, and provider results into KnowledgeSpace as
runtime `KnowledgeNode` values with evidence, provenance, and optional
Information backing.

## Core Idea

SIE processes runtime knowledge around `KnowledgeNode`.

There are three primary KnowledgeNode sources:

- **Information-backed KnowledgeNode**: a runtime KnowledgeNode materialized
  from, or matched to, a CNCF `InformationSpace` Information.
- **GlossaryTerm-backed KnowledgeNode**: a runtime KnowledgeNode materialized
  from, or matched to, curated glossary or BoK term metadata.
- **RdfDerivedKnowledgeNode**: a runtime KnowledgeNode reconstructed from RDF or
  provider data by rule when no curated backing source exists.

Defined Information remains important, but it belongs to the curated
InformationSpace lifecycle. In the SIE runtime context, it appears as backing
source metadata on a KnowledgeNode.

Glossary and BoK terms are also curated sources, but they are not
InformationSpace-managed Information by default. They provide term-managed
semantic anchors for KnowledgeSpace.

`KnowledgeNodeId`, RDF URI, ISBN, Wikidata URI, OpenLibrary ID, application
Entity ID, and Information ID are distinct identifiers. SIE must not collapse
external or curated identifiers into the runtime node id. RDF and provider ids
belong in identity links, external identifiers, source references, or evidence.

## Information-Backed KnowledgeNode

An Information-backed KnowledgeNode is the preferred runtime representation when
SIE can match a search result to Defined Information.

For an Information-backed KnowledgeNode:

- the node has a `KnowledgeNode` identity for runtime traversal and projection;
- the node keeps an Information reference when matching succeeds;
- RDF links and external identifiers function as indexes to find the backing
  Information;
- RDF and vector providers can enrich the node with descriptions, facts,
  related predicates, evidence, and external links;
- curated Information values remain owned by InformationSpace and should not be
  silently overwritten by provider data.

In this mode, RDF and embeddings support lookup, explanation, similarity, and
augmentation of a KnowledgeNode whose authoritative managed source is
InformationSpace.

## GlossaryTerm-Backed KnowledgeNode

A GlossaryTerm-backed KnowledgeNode is the preferred runtime representation when
SIE can match a result to a curated glossary or BoK term.

For a GlossaryTerm-backed KnowledgeNode:

- the node has a KnowledgeNode identity for runtime traversal and projection;
- the node keeps a glossary term reference as backing source metadata;
- term labels, aliases, definitions, and descriptions become presentation and
  semantic metadata;
- term RDF metadata becomes semantic anchors, correspondence candidates,
  classification links, and relationship construction input;
- the glossary/BoK source remains the owner of curated term text and metadata.

Useful RDF metadata on a term includes `primaryRdfUri`, `sameAs`,
`exactMatch`, `closeMatch`, `rdfTypes`, `broader`, `narrower`, `related`,
`definition`, and `source`.

GlossaryTerm-backed nodes make terminology usable as KnowledgeSpace semantic
anchors without forcing every term to become InformationSpace Information.

GlossaryTerm-backed nodes may be sourced from local BoK files or from a
published BoK site. In the published-site case, the BoK site URL acts as a
KnowledgeSource endpoint. CNCF/SIE should read explicit metadata endpoints from
that site, not scrape rendered HTML pages.

The selected v1 metadata contract is
`/metadata/cncf/knowledge-source.json`. Its `sourceRef` corresponds to CNCF
`KnowledgeSourceRef(kind, value, uri)`. Its `resources` array lists the
metadata documents CNCF/SIE may fetch from the site base URL.

Initial resource kinds are:

- `glossary-terms` for `metadata/glossary/terms.json`;
- `rdf-jsonld` for `site.jsonld`;
- `rdf-turtle` for `site.ttl`;
- `rdf-graph-summary` for `metadata/rdf/graph.json`.

The manifest does not carry projection policy. CNCF/SIE profiles interpret the
resources and decide how to construct GlossaryTerm-backed KnowledgeNodes,
relationships, facts, evidence, and provenance.

Example v1 manifest:

```json
{
  "schemaVersion": "cncf.knowledge-source.v1",
  "kind": "bok-site",
  "id": "knowledgehub",
  "label": "KnowledgeHub",
  "sourceRef": {
    "kind": "bok-site",
    "value": "knowledgehub",
    "uri": "https://d3dt6e751djjye.cloudfront.net/"
  },
  "resources": [
    {
      "kind": "glossary-terms",
      "href": "metadata/glossary/terms.json",
      "mediaType": "application/json"
    },
    {
      "kind": "rdf-jsonld",
      "href": "site.jsonld",
      "mediaType": "application/ld+json"
    },
    {
      "kind": "rdf-turtle",
      "href": "site.ttl",
      "mediaType": "text/turtle"
    },
    {
      "kind": "rdf-graph-summary",
      "href": "metadata/rdf/graph.json",
      "mediaType": "application/json"
    }
  ]
}
```

Observed current site state:

- `https://d3dt6e751djjye.cloudfront.net/index.html` is reachable.
- `https://d3dt6e751djjye.cloudfront.net/metadata/glossary/terms.json` is
  reachable, but currently empty.
- the RDF metadata publication path still needs confirmation.

## RdfDerivedKnowledgeNode

An RdfDerivedKnowledgeNode is constructed from RDF networks or other
provider-native structures when no curated Information or glossary backing
source exists yet.

For an RdfDerivedKnowledgeNode:

- SIE reads RDF graph neighborhoods or provider results;
- SIE applies rules to assemble a runtime KnowledgeNode;
- the node can be used for retrieval, graph traversal, explanation, and
  provisional KnowledgeSpace projection;
- the node does not become CNCF-managed Information during search;
- if needed, it can later become a proposed Information through a TKE/CNCF
  review or import flow.

This makes RDF graph data usable in KnowledgeSpace without requiring every RDF
node to already be curated as CNCF Information.

An RdfDerivedKnowledgeNode is not a raw RDF subject renamed as a CNCF node. It
is a KnowledgeSpace runtime object whose RDF/provider data has been classified
into the CNCF object model: identity, presentation, semantics, structure,
sources, evidence, relationships, and facts.

The initial construction profile should reuse the existing Phase 27
Book-to-KnowledgeNode attribute mapping as a concrete driver profile. That
mapping already separates identity anchors, presentation data, semantic types,
classification, authorship/publication relationships, part-whole structure,
source/provenance, and evidence. Later work can generalize the same shape
outside the book/cultural-resource domain.

## Consequences

- TKE remains the primary editor for Information.
- CNCF `InformationSpace` remains the managed lifecycle boundary.
- SIE owns provider-side interpretation, enrichment, RDF/vector indexing, and
  KnowledgeNode reconstruction.
- Confirmed InformationSpace choices drive canonical Information-backed
  KnowledgeNode projection.
- RDF graph traversal should return KnowledgeNode-centered explanations, not
  only raw triples.
- Embedding search should return KnowledgeNode-centered results, not only
  chunks.
- Information promotion is separate from runtime KnowledgeNode construction.

## Working Model

```text
Defined Information
  -> RDF / external-id / embedding indexes
  -> Information-backed KnowledgeNode
  -> enrichment / retrieval / explanation
  -> KnowledgeSpace projection

Glossary / BoK term metadata
  -> local files or published BoK site metadata
  -> RDF metadata / labels / aliases / definitions
  -> GlossaryTerm-backed KnowledgeNode
  -> terminology search / explanation / relationship construction
  -> KnowledgeSpace projection

RDF / provider data
  -> rule-based graph interpretation
  -> RdfDerivedKnowledgeNode
  -> retrieval / explanation / runtime projection
  -> optional promotion proposal for InformationSpace
```

## Open Questions

- What rule language or profile describes RDF-to-KnowledgeNode construction?
- What exact matching rules connect RDF nodes to Defined Information?
- What exact matching rules connect RDF nodes to glossary or BoK terms?
- How should ambiguous Information backing be represented when one RDF node
  matches multiple Information entities?
- How should ambiguous glossary term backing be represented when one RDF node
  matches multiple terms?
- Which RDF predicates are identifying, descriptive, relational, or evidence
  predicates for each KnowledgeNode construction profile?
- What shape should a promotion proposal from RdfDerivedKnowledgeNode to
  Defined Information use?
