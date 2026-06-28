# KnowledgeNode-Centered SIE Search Issues Checklist

Date: 2026-06-28
Status: journal
Scope: SIE / CNCF InformationSpace / CNCF KnowledgeSpace / TKE / RDF search

## Context

This checklist records the current design issues around KnowledgeNode-centered
SIE search. The working assumption is that RDF search may produce the first
result set, then SIE projects each result into a runtime KnowledgeNode.

If the RDF result matches Defined Information in InformationSpace, SIE returns
an Information-backed KnowledgeNode. If the result matches curated glossary or
BoK term metadata, SIE returns a GlossaryTerm-backed KnowledgeNode. If no
curated backing source exists, SIE constructs an RdfDerivedKnowledgeNode by
rule.

## Findings Checklist

- [x] Define the boundary between InformationSpace and KnowledgeSpace.
  - InformationSpace is the CNCF-managed curated source and responsibility
    boundary.
  - KnowledgeSpace is the runtime use and projection boundary.

- [x] Make SIE search KnowledgeNode-centered.
  - RDF search may be the first retrieval step.
  - Returned results should be framed as runtime KnowledgeNode values, not raw
    RDF triples or editable Information records.

- [x] Confirm CNCF KnowledgeNode object model as the baseline.
  - CNCF already defines the runtime object model around `KnowledgeNode`,
    `KnowledgeRelationship`, `KnowledgeFact`, `KnowledgeFrame`, and
    `KnowledgeSourceRef`.
  - SIE should project search results into this model rather than inventing a
    separate node model.
  - `KnowledgeNodeId`, external RDF URI, Information ID, glossary term ID, and
    provider-specific identifier values remain distinct identifiers.

- [x] Separate search from Information promotion.
  - Search may produce an RdfDerivedKnowledgeNode.
  - Promotion to Defined Information should happen through TKE/CNCF review and
    save flow.

- [x] Define SIE KnowledgeNode result profile v1.
  - SIE search uses `KnowledgeFrame(kind = retrieval-result,
    origin.route = sie-retrieval)` as the result envelope.
  - Focus and surrounding runtime subjects are `KnowledgeNode` values.
  - Relationships, facts, evidence, and provenance are represented by the
    existing CNCF `KnowledgeRelationship`, `KnowledgeFact`,
    `KnowledgeEvidence`, and `KnowledgeProvenance` models.
  - The three node profiles are Information-backed KnowledgeNode,
    GlossaryTerm-backed KnowledgeNode, and RdfDerivedKnowledgeNode.

- [x] Specify RDF node to Information-backed KnowledgeNode matching rules.
  - Use `confirmed`, `candidate`, and `rejected` match states.
  - One confirmed Information match produces an Information-backed
    KnowledgeNode.
  - Multiple confirmed Information matches produce an `ambiguousBacking` fact in
    the KnowledgeFrame.
  - Candidate matches without confirmed backing produce an RdfDerivedKnowledgeNode
    with candidate backing evidence.
  - Rejected matches do not back the KnowledgeNode.
  - Record match reason with KnowledgeEvidence and KnowledgeProvenance.

- [x] Specify RDF node to GlossaryTerm-backed KnowledgeNode matching rules.
  - Use the same `confirmed`, `candidate`, and `rejected` match states.
  - One confirmed glossary term match produces a GlossaryTerm-backed
    KnowledgeNode.
  - Multiple confirmed glossary term matches produce an `ambiguousBacking` fact.
  - Candidate term matches without confirmed backing produce an
    RdfDerivedKnowledgeNode with candidate term evidence.
  - Information confirmed match plus glossary confirmed match produces a
    `mixedCuratedBacking` fact rather than an automatic merge.

- [x] Define ambiguous Information backing.
  - If one RDF node matches multiple Information entities, SIE should not choose
    silently.
  - Represent the ambiguity in the KnowledgeFrame with
    `KnowledgeFact(kind = generated, predicate = "ambiguousBacking")`.
  - Use evidence and provenance to point to candidate Information matches and
    the matching operation.

- [x] Define the result shape for Information-backed KnowledgeNode.
  - This is a profile over the existing CNCF KnowledgeNode model, not a new
    node model.
  - Use `KnowledgeSourceRef(kind = "information", value = InformationId)` as
    the primary backing source.
  - Curated Information values have priority in the KnowledgeNode projection.
  - Attach RDF-derived labels, descriptions, types, related predicates, and
    provider values as supplementary facts, relationships, evidence, and
    provenance in the result frame.

- [x] Define the result shape for RdfDerivedKnowledgeNode.
  - This is a profile over the existing CNCF KnowledgeNode model, not a new
    node model.
  - Construct a KnowledgeNode from RDF subject/provider data by rule/profile.
  - Represent construction rule, RDF node, schema/profile, labels,
    supplementary data, evidence, and provenance in the KnowledgeFrame.
  - Do not register it into InformationSpace during search.

- [x] Define GlossaryTerm-backed KnowledgeNode behavior.
  - This is a profile over the existing CNCF KnowledgeNode model, not a new
    node model.
  - Use `KnowledgeSourceRef(kind = "glossary-term", value = termId)` as the
    primary backing source.
  - Treat glossary and BoK terms as curated semantic sources for
    KnowledgeSpace.
  - Keep glossary term references as backing source metadata, not as
    InformationSpace Information IDs.
  - Use term labels, aliases, definitions, and descriptions as presentation and
    semantic metadata.

- [x] Define current Cozy BoK terms.json to GlossaryTerm-backed KnowledgeNode
  mapping.
  - Use the current SmartDox / Cozy BoK `metadata/glossary/terms.json` shape
    as the v1 input contract.
  - Read `id`, `slug`, `title`, `reading`, `category`, `source_path`,
    `public_path`, `definition_html`, `summary`, `aliases`, `term_type`,
    `event`, `actor`, `role`, `article_refs`, `term_refs`, `rdf_refs`,
    `video_refs`, and `quality`.
  - Project `rdf_refs` as RDF supplementary relationships/evidence, not
    confirmed RDF anchors by default.
  - Treat `{ "terms": [] }` as valid empty input.

- [x] Define BoK site KnowledgeSource discovery.
  - Treat a published BoK site URL as a KnowledgeSource endpoint.
  - Read explicit metadata endpoints rather than scraping rendered HTML.
  - Use `/metadata/cncf/knowledge-source.json` as the selected v1 manifest path.
  - Use `sourceRef` as the manifest-level CNCF `KnowledgeSourceRef`.
  - Resolve each `resources.href` relative to the BoK site base URL.
  - Keep projection policy outside the manifest; CNCF/SIE profiles interpret
    resource kinds.

- [x] Define BoK site resource reader v1 scope.
  - `glossary-terms` reads `metadata/glossary/terms.json`.
  - `rdf-jsonld`, `rdf-turtle`, and `rdf-graph-summary` are discovery-only in
    v1.
  - Empty `terms.json` is a valid successful ingestion with 0
    GlossaryTerm-backed KnowledgeNode candidates.
  - Missing, forbidden, unavailable, or unsupported optional resources should
    be recorded as warning/evidence/provenance rather than failing the whole
    ingestion.
  - Reader/parser implementation is a follow-up after the v1 contract.

- [x] Define current BoK site metadata compatibility.
  - `https://d3dt6e751djjye.cloudfront.net/index.html` is reachable.
  - `https://d3dt6e751djjye.cloudfront.net/metadata/glossary/terms.json` is
    reachable but currently empty.
  - Local `metadata/glossary/terms.json` currently has an empty `terms` array.
  - Local `metadata/rdf/graph.json` is a node-summary style graph metadata
    file.
  - RDF metadata exists conceptually, but full RDF reader behavior and public
    endpoint compatibility remain follow-up work.

- [ ] Implement BoK site resource readers.
  - Implement manifest fetch and `glossary-terms` parsing.
  - Build GlossaryTerm-backed KnowledgeNode candidates from non-empty term
    metadata.
  - Target the current Cozy BoK fields listed in the mapping v1 journal.
  - Do not require `schemaVersion` or grouped RDF metadata fields in v1.
  - Keep RDF JSON-LD, Turtle, and graph-summary parsing deferred.
  - Do not scrape BoK HTML pages.

- [ ] Define grouped glossary terms schema v2 if needed.
  - `primaryRdfUri`, `sameAs`, `exactMatch`, `closeMatch`, `broader`,
    `narrower`, `related`, grouped `source`, and grouped `localized` remain
    v2 candidates.
  - SmartDox generator extension and formal JSON schema validation are
    follow-up work.

- [ ] Define BoK KnowledgeSource cache and refresh policy.
  - v1 ingestion scope does not decide whether BoK site metadata is fetched on
    every query, cached per KnowledgeSource, or refreshed by explicit command.
  - Stale detection and retry/backoff policy remain follow-up work.

- [x] Classify glossary term relationships.
  - Map broader/narrower and related term links into KnowledgeRelationship
    values or structure projections.
  - Map exactMatch, closeMatch, sameAs, aliases, and seeAlso-style links into
    structure.correspondences or KnowledgeFact values.
  - Map definitions and source metadata into presentation, sources, evidence,
    and provenance.
  - This follows the generic RDF supplementary data policy; complete
    glossary-specific vocabulary coverage remains follow-up work.

- [ ] Preserve `SemanticChunk` as evidence, not the primary knowledge object.
  - Chunks remain useful as source passages or retrieval evidence.
  - They should not replace KnowledgeNode-centered results.

- [ ] Connect RdfDerivedKnowledgeNode construction to existing SIE concepts.
  - Use `informationView` where it already describes RDF-node-as-information
    interpretation.
  - Use `informationView.concept`.
  - Use `informationView.informationSchemas` only as schema guidance, not as a
    claim that SIE runtime output is an Information record.
  - Treat Information schemas as construction guidance for KnowledgeNode
    profiles, especially for deciding which predicates are required to explain
    a node.

- [x] Clarify RDF supplementary data policy.
  - Classify predicates by generic families: identity/correspondence,
    presentation, semantic/classification, relation, and evidence/provenance.
  - Use `book-cultural-resource` as the initial domain profile driver.
  - Use the Phase 27 Book-to-KnowledgeNode mapping notes as detailed source
    material without duplicating the full tables here.
  - Unknown predicates remain bounded evidence or candidate facts, not stable
    node fields by default.
  - Avoid importing entire external RDF payloads as curated Information,
    KnowledgeNode attributes, or inline frame data.

- [x] Clarify conflict handling between Information-backed and RDF-derived
  data.
  - RDF-derived facts may supplement an Information-backed KnowledgeNode.
  - Conflicting facts should be evidence/candidates, not silent overwrites.
  - Use `KnowledgeFact(kind = generated)` with v1 predicates
    `backingConflict`, `valueConflict`, `ambiguousBacking`, or
    `mixedCuratedBacking`.
  - Put display summaries such as `ambiguityCount`, `conflictCount`, and
    `highestSeverity` in `KnowledgeFrame.attributes`; keep details in facts,
    evidence, provenance, and candidate nodes/relationships.

- [ ] Define ambiguity/conflict severity and projection vocabulary.
  - v1 fixes model placement, but does not yet define severity values.
  - UI projection, MCP JSON projection, sorting, and automatic resolution rules
    are follow-up work.

- [ ] Define backing match score and threshold vocabulary.
  - v1 uses confirmed/candidate/rejected states, but does not define numeric
    scores, score bands, or thresholds.
  - Domain-specific match profiles may later define how label equality,
    exactMatch, closeMatch, external identifiers, and provider-local IDs affect
    candidate ranking.

- [ ] Define additional RDF domain profiles beyond book-cultural-resource.
  - v1 uses book-cultural-resource as the first driver.
  - Other domains need their own predicate classification profiles before
    unknown predicates can become stable node sections, relationships, or facts.

- [ ] Define unknown predicate UI and API projection.
  - v1 keeps unknown predicates as bounded evidence or candidate facts.
  - Review UI and MCP/API projection for those unknown predicates remain
    follow-up work.

- [x] Define promotion proposal shape.
  - RdfDerivedKnowledgeNode can be proposed as Defined Information.
  - Use a KnowledgeFrame-based proposal, not a bare KnowledgeNode-only
    proposal.
  - Minimum shape: `sourceFrameId`, `focusNodeId`,
    `proposedInformationKind`, `proposedFields`, `proposedLinks`,
    `proposedRdfLinks`, `evidenceRefs`, `provenanceRefs`, and `issues`.
  - Map KnowledgeNode sections, KnowledgeRelationship values,
    KnowledgeFact values, evidence, and provenance back into InformationSpace
    fields or candidates.
  - Proposal states are `proposed`, `needs-review`, `accepted`, `rejected`,
    `split-required`, and `merge-required`.
  - Do not create or update Defined Information until the proposal is accepted.

- [ ] Define promotion proposal UI/API projection.
  - v1 fixes the review proposal shape, but does not define TKE UI layout,
    concrete form/API shape, batch promotion, or automatic split/merge rules.

- [ ] Define tests for RDF-first KnowledgeNode search.
  - RDF result matching existing Information returns an Information-backed
    KnowledgeNode.
  - RDF result matching glossary or BoK term metadata returns a
    GlossaryTerm-backed KnowledgeNode.
  - BoK site metadata can produce GlossaryTerm-backed KnowledgeNode values
    without HTML scraping.
  - RDF result without matching Information returns an RdfDerivedKnowledgeNode.
  - Search result uses a `KnowledgeFrame` envelope with focus nodes,
    relationships, facts, evidence, and provenance.
  - Search does not mutate InformationSpace.

- [ ] Preserve identifier boundaries.
  - KnowledgeNodeId, external RDF URI, ISBN, Wikidata URI, OpenLibrary ID,
    application Entity ID, and Information ID are distinct.
  - Matching may connect these identifiers, but must not collapse them into one
    runtime id.
