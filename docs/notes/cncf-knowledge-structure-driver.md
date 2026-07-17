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

## 1.5+hop RDF Explanation Integration

SIE also validates the shared `1.5+hop` Information View concept. The SIE
boundary is provider-side explanation and CNCF projection, not UI rendering.

The concept layers are:

- `informationView`: canonical metadata root for RDF-node-as-Information
  interpretation.
- `informationView.concept`: shared bounded explanation rule, normally
  `1.5+hop`.
- `informationView.informationSchemas`: concrete Information schemas selected
  per node.

Details are recorded in `docs/notes/rdf-1-5-hop-information-view.md`.

## KS-14 Docker Store Validation

KS-14 validates SIE against concrete external stores while keeping CNCF and SIE
on the local JVM.

- Fuseki runs in Docker as the RDF DB at `http://127.0.0.1:9030/ds`.
- Chroma is accessed through the legacy-style `sie-embedding` adapter at
  `http://127.0.0.1:8081`; SIE does not call raw Chroma REST endpoints.
- RDF seed data is loaded into Fuseki through the Graph Store Protocol.
- Vector seed data is loaded through SIE-compatible source/document adapter
  endpoints, never by editing Chroma database files.
- Runtime provider selection is controlled by CNCF resolved
  `textus.sie.*` configuration. The KS-14 launcher translates its matching
  `TEXTUS_SIE_*` environment variables into CNCF configuration arguments for
  the local-JVM stores-only mode. The packaged Docker `textus` launcher uses
  its mounted `.textus/config.yaml` configuration instead, because its command
  surface does not forward arbitrary provider arguments to the CAR runtime.

The validation bundle lives under `docker/ks-14/` and is intentionally a dev
driver. Production store lifecycle, retention, authorization, and deployment
hardening remain future work.
