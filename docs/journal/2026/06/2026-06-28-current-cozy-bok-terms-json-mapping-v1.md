# Current Cozy BoK terms.json Mapping v1

Date: 2026-06-28
Status: journal
Scope: SIE / CNCF KnowledgeSpace / Cozy BoK / SmartDox glossary metadata

## Context

BoK `metadata/glossary/terms.json` already exists in the SmartDox / Cozy BoK
pipeline. SIE v1 should consume that current shape instead of requiring a new
grouped schema first.

The current generator is:

```text
SmartDox DoxSiteDashboard.toGlossaryTermsJsonString
  -> metadata/glossary/terms.json
```

Cozy BoK already uses this file for Glossary dashboard, Term Hub, RDF
navigation, and related metadata-driven pages.

## Current Input Contract

The current top-level shape is:

```json
{
  "terms": []
}
```

An empty `terms` array is valid input.

Known term fields include:

- `id`;
- `slug`;
- `title`;
- `reading`;
- `category`;
- `source_path`;
- `public_path`;
- `definition_html`;
- `summary`;
- `aliases`;
- `term_type`;
- `event`;
- `actor`;
- `role`;
- `article_refs`;
- `term_refs`;
- `rdf_refs`;
- `video_refs`;
- `quality`.

SIE v1 should tolerate missing optional fields and should not require a
`schemaVersion` field.

## Projection to GlossaryTerm-backed KnowledgeNode

Each term is projected as a GlossaryTerm-backed KnowledgeNode candidate.

Projection rules:

- `id`
  - `KnowledgeSourceRef(kind = "glossary-term", value = id)`;
- `title`
  - primary display label/name;
- `reading`
  - localized or reading-oriented presentation metadata;
- `aliases`
  - alternative labels;
- `summary`
  - short description;
- `definition_html`
  - definition source for presentation/evidence;
- `term_type`
  - semantic role/type hint;
- `event`, `actor`, `role`
  - semantic metadata or supporting KnowledgeFact values;
- `quality`
  - quality/supporting diagnostic fact, not canonical semantic identity;
- `category`
  - classification candidate;
- `source_path`, `public_path`
  - source document refs and evidence;
- `article_refs`, `term_refs`, `video_refs`
  - surrounding nodes or KnowledgeRelationship candidates;
- `rdf_refs`
  - RDF supplementary relationships and evidence.

`rdf_refs` do not become confirmed RDF anchors by default. They are interpreted
through SIE backing match rules and RDF supplementary data policy.

## Relationship to Future Grouped Schema

A grouped schema with fields such as:

- `primaryRdfUri`;
- `sameAs`;
- `exactMatch`;
- `closeMatch`;
- `broader`;
- `narrower`;
- `related`;
- grouped `source`;
- grouped `localized`;

may be useful later.

That is a v2 candidate. v1 reads the current Cozy BoK `terms.json` shape and
does not require SmartDox or Cozy BoK generator changes.

## Non-Goals

v1 does not:

- change SmartDox `terms.json` generation;
- change Cozy BoK dashboard or Term Hub readers;
- require a new schema version;
- require grouped RDF metadata fields;
- treat `rdf_refs` as confirmed RDF links automatically;
- convert BoK terms into InformationSpace Information.

## Deferred Work

Deferred beyond v1:

- grouped glossary terms schema v2;
- SmartDox generator extension for grouped RDF metadata;
- complete `rdf_refs` predicate classification;
- localization policy for labels, readings, definitions, and summaries;
- formal JSON schema validation.
