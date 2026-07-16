# Standalone SIE Operation Disposition

Status: APPROVED

This document is the authoritative `P5-40` mapping from the former standalone
SIE public surface to the CAR, CNCF platform behavior, explicit administration,
or removal. The inventory was read from standalone commit
`9ee84356d88c7f77d24fb386607de13967efda73`. Its local `build.sbt` modification
does not affect the source inventory below.

## Disposition Terms

- **CAR**: use the named generated component operation. Input and output types
  are the current CML contract; no legacy JSON compatibility is implied.
- **ADMIN**: use the named non-MCP administration operation.
- **PLATFORM**: CNCF owns the transport or process metadata; it is not an SIE
  business operation.
- **REMOVED**: no alias or response adapter is provided.

## Semantic Operations

| Former surface | Evidence | Disposition | Current route |
|---|---|---|---|
| `SieService.query`, REST `GET/POST /api/query`, CLI `query`, MCP `query` / `tools.sie.query` | `interaction/OperationLanguage.scala`, `interaction/ProtocolHandler.scala`, `server/RestProtocol.scala`, `cli/SieCli.scala`, `resources/mcp.json` | CAR | `SemanticIntegrationEngine.SemanticRetrieval.query` and MCP-ready generated tool of the same identity |
| `SieService.explainConcept`, REST `POST /api/explain` / `/api/explainConcept`, MCP `explainConcept` / `tools.sie.explainConcept` | `interaction/OperationLanguage.scala`, both REST ingress implementations, `resources/mcp.json` | CAR | `SemanticIntegrationEngine.SemanticRetrieval.explain`; callers provide `entityType` and `id` instead of a legacy `name`/`uri` union |
| manifest-only `tools.sie.getNeighbors` | `src/main/resources/mcp.json`; absent from `SieOperation` and the executable service | REMOVED | Use `SemanticRetrieval.query` or `explain` for evidence-bearing retrieval; there is no graph-neighborhood response alias |
| legacy `QueryResult`, `RagResult`, `Concept`, `Passage`, and graph JSON | standalone interaction and RAG result models | REMOVED | Use generated `SemanticQueryResponse` and optional CNCF KnowledgeFrame output |

## Query Response Breaking Change

`SemanticRetrieval.query` and `SemanticRetrieval.explain` both return the CML
value type `SemanticQueryResponse`. Its current fields are `query`, `results`,
`rdfResults`, `knowledgeFrameId`, `knowledgeSpaceState`, `knowledgeCounts`, and
optional `knowledgeFrame`. The `results` entries use the current
`SemanticChunk` fields; `rdfResults` uses the current `RdfConcept` fields.

There is no response adapter, field alias, or shape-preserving translation for
standalone `QueryResult`, `RagResult`, `Concept`, `Passage`, or graph JSON.
Likewise, no legacy REST `/api/query` or `/api/explain` response, standalone CLI
response, or legacy MCP response is part of the CAR compatibility contract.
Clients must consume the generated CML/OpenAPI/Help contract for the selected
CNCF transport. A caller that needs a reusable knowledge artifact requests the
current optional CNCF KnowledgeFrame output; it does not receive a legacy RAG
response envelope.

## Runtime And Administration

| Former surface | Disposition | Current route |
|---|---|---|
| `GET /status` dependency readiness | CAR | `SemanticIntegrationEngine.SemanticRetrieval.status` |
| `GET /health` process liveness | PLATFORM | CNCF server/deployment health; no SIE operation alias |
| `GET /version` | PLATFORM | CAR descriptor, component Help, and catalog metadata |
| `GET /status/schema` and `GET /status/v0.1` | REMOVED | Generated current operation schemas and OpenAPI replace the standalone status schemas |
| `POST /admin/init-chroma` and `RagService.initChroma` | ADMIN | `SemanticIntegrationEngine.KnowledgeStoreAdmin.initializeChroma` |
| standalone Fuseki preload/init scripts | ADMIN | `KnowledgeStoreAdmin.initializeFuseki` or deployment-owned provider initialization |
| standalone automatic Vector rebuild/recovery | ADMIN | `SemanticRetrieval.rebuild` plus `getRebuildStatus`, `cancelRebuild`, and `retryRebuild`; `KnowledgeStoreAdmin.rebuildChroma` remains an explicit provider command |
| rendered `HtmlIndexer` invocation | ADMIN | `KnowledgeStoreAdmin.indexHtmlSite`; metadata-first BoK ingestion never invokes it |

## Protocol And Transport

| Former surface | Disposition | Current route |
|---|---|---|
| WebSocket `/mcp`, JSON-RPC `initialize`, `tools/list`, `tools/call` | PLATFORM | CNCF aggregates service/operation-level MCP-ready declarations at SAR `/mcp` |
| WebSocket `/chatgpt` | REMOVED | No ChatGPT-specific transport alias |
| standalone REST `/api/*` protocol and direct CLI HTTP wrapper | REMOVED | Invoke generated CNCF component operations through supported CNCF CLI/Web transports |
| standalone MCP manifest merge behavior | REMOVED | CNCF generates the tool catalog from CML and CAR/SAR MCP policy |

Transport removal does not remove the mapped semantic capability. It removes
standalone routing and response-shape compatibility. Administration, ingestion,
and rebuild operations remain non-MCP unless a later CML policy explicitly
changes that boundary.

## Closure Evidence

`StandaloneOperationDispositionSpec` proves that every retained CAR/ADMIN target
exists in the generated operation definitions, that `query` and `explain` both
declare `SemanticQueryResponse`, and that legacy operation and response names
are absent from generated declarations and SIE MCP-ready policy. This closes
`P5-40` and `P5-44`. Dataset migration and operator procedures are closed by
`P5-41` through `P5-43`.
