# RDF 1.5+hop Information View Integration

Date: 2026-06-23
Status: concept note
Scope: SIE / TKE / CNCF / Cozy BoK

## Purpose

SIE is the runtime/provider-side integration point for the shared `1.5+hop`
RDF explanation concept. It should consume and expose the same metadata shape
used by TKE, CNCF, and Cozy BoK, while keeping RDF DB / Vector DB provider
behavior inside SIE.

## Concept Layers

SIE should use the same three-layer model:

1. `informationView`: the canonical metadata root for RDF-node-as-Information
   interpretation.
2. `informationView.concept`: graph explanation concept, normally `1.5+hop`.
3. `informationView.informationSchemas`: concrete Information schemas selected
   per node.

`Information` is not one schema. SIE may receive different Information schemas
from TKE materialization, publication metadata, or RDF provider-specific
projection.

## SIE Responsibilities

SIE owns:

- RDF DB provider lookup and graph retrieval;
- Vector DB retrieval and hybrid ranking;
- provider-specific explanation support;
- projection from provider output into CNCF `KnowledgeFrame` /
  `KnowledgeSpace` structures;
- preserving provider provenance and diagnostics.

SIE should not hard-code Cozy UI behavior or TKE editor classes. It should
accept or produce the shared 1.5+hop metadata contract.

## Metadata Contract

Provider-side explanation metadata may include:

```json
{
  "informationView": {
    "name": "cncf-rdf-1.5-hop-information-view-v1",
    "label": "CNCF RDF 1.5+hop Information View",
    "concept": "1.5+hop",
    "informationSchemas": [
      {
        "name": "rdf-concept-information-v1",
        "label": "RDF Concept Information",
        "match": {"nodeTypes": ["concept", "uri"]},
        "requiredPredicates": ["rdf:type"],
        "descriptivePredicates": ["rdfs:label", "skos:definition"],
        "outgoingRequiredPredicates": ["rdfs:seeAlso"],
        "incomingRequiredPredicates": []
      }
    ],
    "predicateProfile": {
      "name": "cncf-rdf-1.5-hop-v1"
    }
  }
}
```

A provider result node may select a schema explicitly:

```json
{
  "id": "https://example.com/concept/1",
  "node_type": "concept",
  "informationSchema": "rdf-concept-information-v1",
  "schema": {
    "descriptivePredicates": ["schema:description"],
    "incomingRequiredPredicates": ["schema:mentions"]
  }
}
```

## Runtime Semantics

For `SemanticRetrieval.explain` and future CNCF KnowledgeSpace traversal:

1. Resolve the focused RDF / knowledge node through the RDF DB provider.
2. Return direct 1-hop relationships.
3. Select the concrete Information schema for each visible node.
4. Add only schema-required explanatory relationships.
5. Preserve evidence/provenance and provider diagnostics.
6. Keep the output deterministic and bounded.

SIE may compute this directly, delegate it to a provider, or return enough
metadata for a downstream CNCF/Cozy consumer to compute the focused view.

## Boundary

- TKE defines editable Information semantics and may materialize concrete
  Information schemas.
- SIE integrates providers and exposes explanation/projection behavior.
- CNCF defines storage-neutral KnowledgeSpace boundaries and default predicate
  roles.
- Cozy BoK renders graph/triples/dashboard views from published metadata.

SIE should not scan BoK publication directories or generated Cozy output. It
should operate through provider contracts and CNCF projection surfaces.

## Follow-Up

- Add SIE-side tests once `SemanticRetrieval.explain` carries 1.5+hop metadata.
- Decide whether Fuseki provider should compute 1.5+hop expansion or only return
  raw neighborhood plus schema metadata.
- Align future MCP `sie.explain` output with `informationView` metadata.
