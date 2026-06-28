# SIE RDF Supplementary Data Policy v1

Date: 2026-06-28
Status: journal
Scope: SIE / CNCF KnowledgeSpace / RDF provider data / predicate classification

## Context

SIE search may retrieve RDF/provider predicates before a result is matched to
Information, glossary term metadata, or an RdfDerivedKnowledgeNode profile.
Those predicates must be classified before they are projected into CNCF
KnowledgeSpace.

The v1 policy separates:

- a generic RDF predicate family policy; and
- an initial domain profile, `book-cultural-resource`.

This keeps generic SIE behavior separate from TKE Book-specific mapping.

## Core Policy

RDF/provider data is supplementary runtime knowledge unless it has been
confirmed through InformationSpace, glossary/BoK metadata, or a domain profile.

SIE must not:

- inline raw RDF graphs into KnowledgeNode or KnowledgeFrame;
- inline full provider payloads into KnowledgeNode or KnowledgeFrame;
- silently overwrite curated Information or glossary values;
- promote unknown predicates into stable node fields by default;
- use `KnowledgeNode.attributes` as a dumping ground for raw RDF predicates.

Stable knowledge should be projected into delegated `KnowledgeNode` sections,
`KnowledgeRelationship`, `KnowledgeFact`, `KnowledgeEvidence`, and
`KnowledgeProvenance`.

Unknown or unsupported predicates should remain as evidence, candidate facts,
or profile-specific temporary attributes until a domain profile classifies
them.

## Generic Predicate Families

### Identity and Correspondence

Examples:

- `owl:sameAs`
- `schema:sameAs`
- `skos:exactMatch`
- `skos:closeMatch`
- external identifiers and provider-local IDs

Targets:

- RDF link candidates;
- `KnowledgeNode.identity.externalIdentifiers`;
- `KnowledgeNode.structure.correspondences`;
- `KnowledgeRelationship` or `KnowledgeFact` with evidence;
- promotion proposal RDF link candidates.

These predicates do not automatically become confirmed `sameAs`. They are
interpreted through backing match rules and InformationSpace or glossary review
state.

### Presentation

Examples:

- `rdfs:label`
- `skos:prefLabel`
- `skos:altLabel`
- `schema:name`
- `schema:alternateName`
- `schema:description`
- `rdfs:comment`

Targets:

- `KnowledgeNode.presentation`;
- field candidates for promotion proposals;
- supplementary facts and evidence when the value conflicts with curated
  Information or glossary metadata.

Presentation values are display-facing. Language tags and source metadata
should be preserved through evidence or provenance.

### Semantic Type and Classification

Examples:

- `rdf:type`
- `schema:about`
- `dcterms:subject`
- `schema:genre`
- `schema:keywords`
- `skos:broader`
- `skos:narrower`

Targets:

- `KnowledgeNode.semantics.semanticTypes`;
- `KnowledgeNode.structure.classifications`;
- `KnowledgeRelationship`;
- `KnowledgeFact`;
- classification candidates in promotion proposals.

The profile decides whether a predicate is a semantic type, classification,
subject relationship, or broader/narrower concept relationship.

### Relation

Examples:

- `schema:author`
- `dcterms:creator`
- `schema:editor`
- `schema:publisher`
- `schema:isPartOf`
- `schema:hasPart`
- `schema:citation`
- `dcterms:references`

Targets:

- `KnowledgeRelationship`;
- `KnowledgeRelationship` qualifiers;
- derived `KnowledgeNode.structure` convenience projections;
- Information Link candidates in promotion proposals.

The relationship remains the canonical edge. Node structure is a projection for
operation and traversal.

### Evidence and Provenance

Examples:

- `prov:wasDerivedFrom`
- `prov:wasGeneratedBy`
- `prov:generatedAtTime`
- `dcterms:source`
- named graph URI
- source graph identifier

Targets:

- `KnowledgeEvidence`;
- `KnowledgeProvenance`;
- `KnowledgeNode.sources`;
- `KnowledgeFrame.sourceRefs`.

Evidence records concrete support. Provenance records how the knowledge was
obtained or generated.

## Book-Cultural-Resource Profile

The initial domain driver is `book-cultural-resource`.

This profile uses Phase 27 Book-to-KnowledgeNode mapping as the detailed source
for book, textual work, edition, volume, person, organization, classification,
and citation mapping.

The v1 profile classifies:

- authorship, editorship, and publisher predicates as `KnowledgeRelationship`
  values and Information Link candidates;
- work-edition, series-volume, book-chapter, citation, part-whole, and
  membership predicates as relationships with qualifiers and structure
  projections;
- ISBN, DOI, OpenLibrary, Wikidata, DBpedia, NDL, and source-local identifiers
  as external identifiers or RDF link candidates depending on source profile;
- title, alternative title, localized title, description, summary, and abstract
  predicates as presentation data or field candidates;
- subject, genre, NDC/NDLC, DBpedia category, Wikidata class, and SKOS concept
  predicates as classification candidates;
- publication date, language, volume number, edition number, and series data as
  facts, temporal metadata, relationship qualifiers, or field candidates
  depending on the mapping profile.

Stable book knowledge belongs in delegated KnowledgeNode sections,
KnowledgeRelationship, or KnowledgeFact. `KnowledgeNode.attributes` is only for
temporary profile extension values that have not yet earned a stable mapping.

## Unknown Predicate Handling

Unknown predicates should be preserved only as bounded evidence or candidate
facts.

The default handling is:

- keep source predicate, object summary, source graph, and provenance;
- avoid projecting the predicate into stable node sections;
- allow later domain profiles to classify the predicate;
- expose enough review information for promotion proposal or diagnostic UI;
- avoid importing the entire external RDF payload.

This lets SIE remain useful for exploration without turning KnowledgeSpace into
an unbounded RDF payload store.

## Relationship to Existing Mapping Notes

This journal entry fixes the SIE runtime policy direction. It does not replace
the more detailed Phase 27 mapping notes.

Detailed source notes:

- `knowledge-node-rdf-predicate-attribute-mapping.md`;
- `phase-27-book-to-knowledge-node-attribute-mapping.md`.

Those notes contain detailed predicate and book mapping examples. This v1 note
records how SIE should use that mapping: generic policy first, then selected
domain profile.

## Remaining Open Issues

The v1 policy leaves these follow-up decisions open:

- domain-specific predicate profiles beyond `book-cultural-resource`;
- UI projection for unknown predicates;
- MCP JSON projection for supplementary RDF evidence;
- score and threshold vocabulary for candidate predicates;
- BoK RDF endpoint publication path and compatibility;
- full glossary term RDF vocabulary coverage.
