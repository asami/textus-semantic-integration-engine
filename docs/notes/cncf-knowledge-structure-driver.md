# CNCF Knowledge Structure Driver Context

This note records how `textus-sie` validates CNCF Phase 25 knowledge-structure
boundaries. It is a driver-context note, not a change to the SIE runtime model.

## Driver Role

`textus-sie` validates the CNCF knowledge model by exercising RDF DB, Vector DB,
semantic retrieval, explanation, status, and MCP-facing service needs.

The driver should reveal CNCF platform requirements while keeping SIE-specific
provider and retrieval behavior in this application/component.

## SIE-Owned Responsibilities

SIE owns:

- RDF DB SPI and provider behavior.
- Vector DB SPI and provider behavior.
- Fuseki and Chroma provider integration.
- embedding implementation.
- hybrid retrieval ranking.
- MCP tool semantics.
- `SemanticQueryResponse.results: SemanticChunk*` retrieval output.

`SemanticChunk` remains SIE retrieval output. It is not the CNCF
`KnowledgeNode` or `KnowledgeRelationship` runtime schema.

## CNCF-Expected Responsibilities

CNCF is expected to provide:

- `KnowledgeSpace` as the future boundary for knowledge lookup, traversal,
  projection, explanation, evidence/provenance lookup, and WorkingSet
  inspection.
- storage-neutral query/projection surfaces.
- service/operation publication surfaces used by MCP adapters.
- admin/debug projection for structured knowledge status.
- structured status visibility for provider readiness and future
  KnowledgeSpace WorkingSet readiness.

`TagSpace` remains separate and continues to own strict-tree Tag behavior.

## Operation Mapping

- `SemanticRetrieval.query` validates search/explanation projection needs.
- `SemanticRetrieval.explain` validates node-centric evidence/provenance needs.
- `SemanticRetrieval.status` validates provider and future WorkingSet readiness
  projection needs.
- `Mcp.initialize`, `Mcp.listTools`, and `Mcp.callTool` validate CNCF
  service/operation publication for MCP-facing behavior.

SIE does not require CNCF core to add a SIE-specific MCP runtime path.

## KS-12 Runtime Realization

KS-12 adds an explicit projection from SIE provider output to CNCF
`KnowledgeSpace` data:

- `SemanticChunk` is projected as document/chunk `KnowledgeNode` values,
  `has-part` relationships, evidence, generated facts, and provenance.
- RDF provider concepts are returned as `RdfConcept` and can also be projected
  as concept `KnowledgeNode` values.
- `SemanticRetrieval.query` can return RDF-oriented results and CNCF
  KnowledgeFrame results in the same response.
- `registerKnowledgeSpace=false` lets callers receive the projected frame
  without mutating component `KnowledgeSpace`.
- `registerKnowledgeSpace=true` stores the projected snapshot in the
  component-owned `KnowledgeSpace`.
- `includeKnowledgeFrame=true` returns a compact KnowledgeFrame/snapshot
  projection for one-shot callers.

Fuseki and Chroma provider code remains in this repository. CNCF core only
sees the storage-neutral `KnowledgeFrame` / `KnowledgeWorkingSetSnapshot`
model.

## KS-13 MCP Validation

KS-13 validates the same behavior through CNCF MCP publication and JSON-RPC
dispatch:

- `sie.query` and `sie.explain` accept `includeKnowledgeFrame` and
  `registerKnowledgeSpace`.
- `registerKnowledgeSpace=true` stores the projected snapshot in the
  component-owned CNCF `KnowledgeSpace`.
- `registerKnowledgeSpace=false` returns the KnowledgeFrame projection as a
  JSON string without mutating `KnowledgeSpace`.
- `sie.status` reports RDF DB, Vector DB, embedding, `knowledgeSpaceState`, and
  `knowledgeCounts`.
- SIE MCP tools are still SIE-owned semantics, but discovery and invocation are
  validated through CNCF's generic `meta.mcp`, `spec.export.mcp`, and `/mcp`
  surfaces.
