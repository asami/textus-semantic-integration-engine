# Legacy SIE Provider Disposition

Status: APPROVED

Phase 6 supersession: BoK source interpretation and BoK MCP operations moved to
`textus-bok`. The retained SIE decisions in this document are generic optional
HTML indexing, provider-owned embedding, and no standalone query compatibility.

This document closes the Phase 3 decision boundary for behavior that existed in
the former standalone Semantic Integration Engine but is not part of the CAR
component contract.

## Decision Summary

| Legacy responsibility | CAR disposition |
|-----------------------|-----------------|
| `HtmlIndexer` rendered-page crawl | Retained as an explicit administration command |
| `SiteJsonCrawler` and `HtmlFetcher` | Replaced by bounded same-origin ingestion |
| Direct Chroma writes from the indexer | Replaced by Vector DB SPI dataset operations |
| `EmbeddingEngine` implementations | Not migrated into the CAR |
| Production embedding | Owned by the Vector DB provider adapter |
| Legacy `QueryAction` and `RagResult` contract | No compatibility contract |

## HTML Indexing

SIE does not interpret BoK metadata or crawl rendered BoK HTML. Domain metadata
is published through the provider-neutral `KnowledgeFederation` component
contract.

The `HtmlIndexer` capability remains available through the explicit
`KnowledgeStoreAdmin.indexHtmlSite` command for non-BoK documents. It reads a
JSON-LD `@graph`, follows only same-origin `.html` resources, extracts rendered
main content, and replaces one source-owned Vector DB dataset through
`VectorDbProvider`.

This command is opt-in and independent of provider-neutral metadata
publication. The standalone crawler and direct Chroma write implementation are
not copied into the CAR.

## Embedding Ownership

The CAR exposes text-oriented operations through `VectorDbProvider`; it does
not expose embedding vectors, model selection, or embedding credentials in CML.

- The in-memory provider uses deterministic lexical scoring for tests and local
  operation.
- The production Chroma path uses the `sie-embedding` adapter. The adapter owns
  model selection, vector generation, retries, and credentials.
- OpenAI and OSS embedding clients from the standalone SIE are not copied into
  the CAR runtime.

This boundary keeps production embedding replaceable without coupling
`SemanticRetrieval` or MCP operations to a concrete model or vector database.

## Query Compatibility

Legacy query compatibility is intentionally not provided. The standalone
`QueryAction`, HTTP/WebSocket query endpoints, `RagResult`, `ConceptHit`,
`PassageHit`, and graph JSON schemas are not public compatibility targets for
the CAR.

The canonical CAR contracts are the generated CML services and SIE's generic
MCP `query`, `explain`, and `status` tools.

BoK terminology and CAR/SAR existence discovery are provided by `textus-bok`.
Detailed component search, version/runtime compatibility, dependencies,
operations, artifacts, manuals, and reuse guidance are provided by the
independent `textus-cbd-support` CAR.

Consumers migrate to these contracts according to their intended use case.
No response-shape adapter, endpoint alias, or legacy golden-result suite is
required. Current behavior is judged by evidence-bearing CAR semantics rather
than equivalence to standalone SIE output.

## Consequences

- The CAR remains knowledge-domain-neutral while retaining explicit HTML
  indexing as an administration operation.
- Embedding remains behind the Vector DB SPI and outside the CML operation
  surface.
- Legacy query behavior cannot block Phase 3 closure.
- Subphase 3.7 verifies the two current product outcomes through MCP without a
  legacy compatibility layer.
