# BoK KnowledgeSource Ingestion v1

Date: 2026-06-28
Status: journal
Scope: SIE / CNCF KnowledgeSpace / BoK site metadata / KnowledgeSource ingestion

## Context

A published BoK site can act as a CNCF/SIE KnowledgeSource endpoint. SIE should
read explicit metadata from the site instead of scraping rendered HTML.

The v1 ingestion target is deliberately small:

- read the BoK KnowledgeSource manifest;
- read `glossary-terms`;
- project glossary terms as GlossaryTerm-backed KnowledgeNode candidates;
- discover RDF resources but defer RDF parsing/projection.

## Input and Discovery

The input is a BoK site base URL.

The first fetch is:

```text
/metadata/cncf/knowledge-source.json
```

The manifest provides:

- `sourceRef`, used as the BoK site `KnowledgeSourceRef`;
- `resources`, a list of metadata resources to fetch or record.

`resources.href` is resolved relative to the BoK site base URL.

HTML scraping is not allowed. SIE should read only the metadata contract and
the resources named by the manifest.

## v1 Resource Reader Scope

v1 reader scope:

- `glossary-terms`

v1 discovery-only resources:

- `rdf-jsonld`
- `rdf-turtle`
- `rdf-graph-summary`

For discovery-only resources, v1 records resource references and may create
evidence/provenance, but it does not parse RDF JSON-LD, Turtle, or graph
summary into KnowledgeNodes yet.

## Empty and Missing Resources

`metadata/glossary/terms.json` may be valid and empty.

If `terms.json` is empty, ingestion succeeds and produces:

```text
0 GlossaryTerm-backed KnowledgeNode candidates
```

Optional resources that are missing, forbidden, or unavailable should not fail
the whole ingestion. Examples:

- 404 Not Found;
- 403 Forbidden;
- missing optional resource entry;
- unsupported media type for a deferred resource kind.

Those conditions should be represented as warnings, evidence, or provenance in
the ingestion result, not as automatic KnowledgeSource failure.

The manifest itself is different: if the manifest cannot be read or parsed,
v1 cannot discover the KnowledgeSource contract.

## GlossaryTerm Projection

Each glossary term becomes a GlossaryTerm-backed KnowledgeNode candidate.

Projection rules:

- term ID, label, aliases, definition, and description map to
  `KnowledgeNode.presentation`;
- term RDF metadata maps to identity, correspondence, classification, or
  relationship candidates according to the RDF supplementary data policy;
- BoK site source and glossary resource URL map to `KnowledgeSourceRef`,
  `KnowledgeEvidence`, and `KnowledgeProvenance`;
- source term metadata remains owned by the BoK/glossary source;
- ingestion does not create or update InformationSpace Information.

The output shape is:

```text
KnowledgeFrame(kind = retrieval-result or source-context)
  -> GlossaryTerm-backed KnowledgeNode candidates
  -> evidence for the term metadata source
  -> provenance for the ingestion operation
```

The exact runtime operation/API shape is left for implementation.

## Current Observed BoK Metadata

Current local BoK metadata includes:

- `metadata/glossary/terms.json`;
- `metadata/rdf/graph.json`;
- `site.jsonld`;
- `site.ttl`.

The currently observed `terms.json` is valid but empty:

```json
{
  "terms" : [
  ]
}
```

The currently observed `metadata/rdf/graph.json` is a node-summary style graph
metadata file. v1 records it as a discovered RDF graph summary resource but
does not parse it into KnowledgeNodes.

## Deferred Work

Deferred beyond v1:

- RDF JSON-LD reader;
- RDF Turtle reader;
- RDF graph-summary projection;
- cache and refresh policy;
- full glossary term schema validation;
- public RDF endpoint compatibility checks;
- retry/backoff policy;
- authentication or private BoK site support.
