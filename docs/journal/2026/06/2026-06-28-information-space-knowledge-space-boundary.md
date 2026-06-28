# InformationSpace and KnowledgeSpace Boundary

Date: 2026-06-28
Status: journal
Scope: SIE / CNCF InformationSpace / CNCF KnowledgeSpace / TKE / RDF

## Context

This journal entry records the current understanding of the boundary between
CNCF `InformationSpace` and CNCF `KnowledgeSpace`, especially for the
KnowledgeNode-centered SIE runtime approach.

The main design question is how CNCF-managed Information, RDF-derived knowledge,
and runtime search/explanation should relate to each other.

## Working Definition

`InformationSpace` is the CNCF-managed curated source of knowledge.

`KnowledgeSpace` is the runtime knowledge context used for search, traversal,
explanation, and working-set projection.

In short:

```text
InformationSpace
  = CNCF-managed curated source of knowledge
  = Information-centered

KnowledgeSpace
  = runtime knowledge context
  = KnowledgeNode-centered
  = materialized Information-backed KnowledgeNodes
    + GlossaryTerm-backed KnowledgeNodes
    + RDF/vector/provider-derived KnowledgeNodes or enrichment
```

## InformationSpace

InformationSpace owns the managed lifecycle of `Information`.

It is the place for:

- authoring and import staging;
- editable Information values;
- field states such as imported, inferred, stable, ignored, or untouched;
- validation issues;
- identity bindings and RDF links;
- authority and resolution candidates;
- conflicts;
- confirmation and publication status.

TKE edits InformationSpace. Book, Person, Organization, Textual Work, Textual
Edition, and related domain objects are represented as CNCF-managed Information
when they are inside this boundary.

InformationSpace is therefore a responsibility boundary. Data inside it is data
that CNCF is responsible for managing, reviewing, validating, confirming, and
publishing.

Confirmed InformationSpace choices drive canonical KnowledgeNode projection.
External RDF anchors, resolver matches, and provider values become canonical
identity, correspondence, relationship, or fact data only after the relevant
InformationSpace review and confirmation flow.

## KnowledgeSpace

KnowledgeSpace is the runtime semantic projection used by applications,
retrieval, graph traversal, explanation, and MCP-facing tools.

It can contain:

- KnowledgeNode values materialized from confirmed Information;
- Information-backed KnowledgeNode values matched to Defined Information;
- GlossaryTerm-backed KnowledgeNode values matched to curated glossary or BoK
  term metadata;
- RdfDerivedKnowledgeNode values reconstructed from RDF/provider data;
- KnowledgeRelationship values derived from Information links or RDF predicates;
- KnowledgeFact values and evidence;
- KnowledgeFrame and KnowledgeWorkingSetSnapshot projections;
- RDF/vector/provider-derived enrichment used in the current runtime context.

KnowledgeSpace is not the primary editing surface. It is the execution context
for using knowledge.

KnowledgeSpace backing sources are not limited to InformationSpace. Glossary
and BoK term metadata can also be curated semantic sources. These term sources
do not become TKE-managed Information by default; they supply
GlossaryTerm-backed KnowledgeNodes for terminology search, explanation, and RDF
navigation.

A published BoK site can be used as a KnowledgeSource endpoint. When a BoK site
URL is configured, CNCF/SIE should resolve knowledge metadata from explicit
metadata endpoints instead of scraping the rendered HTML site. The site can
provide glossary term metadata, RDF metadata, and future CNCF-specific metadata
for KnowledgeSpace projection.

The selected v1 manifest path is `/metadata/cncf/knowledge-source.json`.
The manifest is the KnowledgeSource contract that prevents HTML scraping. It is
metadata about a knowledge source, not InformationSpace-managed Information.

The manifest has two main parts:

- `sourceRef`, corresponding to CNCF `KnowledgeSourceRef(kind, value, uri)`;
- `resources`, a list of metadata documents to fetch relative to the BoK site
  base URL.

The initial resource kinds are `glossary-terms`, `rdf-jsonld`, `rdf-turtle`,
and `rdf-graph-summary`. CNCF/SIE profiles interpret those resources; the
manifest itself does not encode projection policy.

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

The current BoK site at `https://d3dt6e751djjye.cloudfront.net/index.html` is
reachable. Its `metadata/glossary/terms.json` endpoint is reachable but
currently empty. The public RDF metadata endpoint path still needs confirmation.

## RDF and Provider Data

RDF and provider data can play different roles depending on which boundary is
being considered.

For Defined Information in InformationSpace:

- RDF links and external identifiers work as indexes for finding Information;
- RDF/provider facts can enrich Information as evidence or candidates;
- RDF payloads should not silently overwrite curated Information values.

For KnowledgeSpace:

- RDF graph results can be projected into runtime KnowledgeNode values;
- RDF neighborhoods can supplement Information-backed KnowledgeNodes;
- RDF metadata on glossary terms can create GlossaryTerm-backed semantic
  anchors and term relationships;
- RDF-only nodes can be reconstructed as RdfDerivedKnowledgeNodes in the current
  runtime context.

This means RDF is not simply copied into InformationSpace. RDF is interpreted as
KnowledgeSpace runtime knowledge, and only becomes managed Information through
an explicit review or promotion flow.

RDF anchors are not automatic `sameAs` assertions. They are candidates for
identity or correspondence. InformationSpace review decides whether an anchor is
the selected RDF node identity, same resource, same concept, exact match, close
match, weak source alignment, or only evidence.

`KnowledgeNodeId`, external RDF URI, external identifier, application Entity ID,
and Information ID are distinct. KnowledgeSpace can connect them through
identity links, external identifiers, bindings, relationships, facts, evidence,
and provenance, but it should not collapse them into the same identifier.

## Search Implication

SIE search should be RDF-first only in the retrieval sense, not in the ownership
sense.

The intended flow is:

```text
RDF search result
  -> construct or match KnowledgeNode
     -> if Defined Information exists:
          return Information-backed KnowledgeNode
     -> if curated glossary or BoK term metadata exists:
          return GlossaryTerm-backed KnowledgeNode
     -> if no Defined Information exists:
          construct RdfDerivedKnowledgeNode by rule
```

Defined Information remains the preferred managed Information source when a
match exists, and glossary/BoK terms are preferred curated terminology sources
when a term match exists. The SIE runtime result is still a KnowledgeNode.
RdfDerivedKnowledgeNode is a KnowledgeSpace runtime view until it is promoted
through a TKE/CNCF review flow.

The `1.5+hop` rule belongs here as a bounded runtime explanation rule. It is
not arbitrary external graph traversal. It adds schema-required meaning context
around a focused node, using Information schema metadata and node-level
metadata to decide which nearby triples, relationships, facts, evidence, and
provenance are needed for explanation.

RDF metadata attached to a glossary term can participate in the same bounded
explanation rule. A term-backed node may be the focused node or a surrounding
node when its RDF anchors, broader/narrower links, related links, definitions,
or sources are needed to explain the current KnowledgeFrame.

## Current Conclusion

The practical distinction is:

- InformationSpace is the managed source and responsibility boundary.
- InformationSpace is Information-centered.
- KnowledgeSpace is the runtime use and projection boundary.
- KnowledgeSpace is KnowledgeNode-centered.

This supports the revised SIE approach:

- Defined Information belongs to InformationSpace.
- Glossary and BoK terms can be curated KnowledgeSpace backing sources without
  becoming InformationSpace Information.
- Published BoK sites can provide KnowledgeSource metadata for
  GlossaryTerm-backed KnowledgeNode construction.
- SIE returns runtime KnowledgeNode results.
- RDF and embedding indexes help find, explain, and enrich
  Information-backed KnowledgeNodes.
- RDF metadata on glossary terms helps find, explain, and connect
  GlossaryTerm-backed KnowledgeNodes.
- RDF-only knowledge can be reconstructed in KnowledgeSpace as
  RdfDerivedKnowledgeNode values.
- Promotion from runtime KnowledgeNode to managed Information must go through
  InformationSpace review and confirmation.

## Open Follow-ups

- Define the concrete RdfDerivedKnowledgeNode model used by SIE.
- Define the matching rules from RDF node to Defined Information backing.
- Define the matching rules from RDF node to glossary or BoK term backing.
- Define the ambiguity result when one RDF node matches multiple Information
  entities or multiple glossary terms.
- Define which RDF predicates are identifying, descriptive, relational, or
  evidence predicates for each KnowledgeNode construction profile.
- Define how runtime reconstructed KnowledgeNode values can be proposed for
  promotion into InformationSpace.
