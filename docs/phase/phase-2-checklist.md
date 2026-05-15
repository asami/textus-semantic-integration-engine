# Phase 2 Checklist

Phase: Provider SPI and Descriptor Binding

Closure condition:

- Every checklist item below is `[x]`.
- `docs/phase/phase-2.md` records final `sbt test cozyBuildCAR` evidence after
  the Phase 2 implementation and documentation changes are present.

## Provider SPI

- [x] RDF DB SPI exists for graph lookup, concept search, entity explanation,
  and provider health.
- [x] Vector DB SPI exists for collection management, document/chunk upsert,
  semantic search, rebuild behavior, and provider health.
- [x] Provider status models expose provider name, readiness, and failure
  details without leaking provider-specific implementation classes into the CML
  surface.
- [x] Provider SPI contracts are covered by tests using in-memory providers.

## In-Memory Providers

- [x] `InMemoryRdfDbProvider` supports connection tests and deterministic
  concept/entity responses.
- [x] `InMemoryVectorDbProvider` supports document/chunk upsert, semantic
  search, rebuild, and provider health checks.
- [x] Existing Phase 1 register, index, query, explain, rebuild, and status
  behavior remains available through in-memory providers.

## Semantic Retrieval Runtime

- [x] `SemanticRetrieval.status` reports RDF DB and Vector DB provider state
  through SPI.
- [x] `SemanticRetrieval.query` uses Vector DB SPI as the retrieval path and RDF
  DB SPI for enrichment where available.
- [x] `SemanticRetrieval.explain` uses RDF DB SPI as the explanation path and
  Vector DB SPI for supporting evidence where available.
- [x] Missing or unavailable providers return observable degraded status or
  action errors covered by tests.

## External Provider Boundaries

- [x] Fuseki provider exists as the RDF DB implementation boundary.
- [x] Chroma provider exists as the Vector DB implementation boundary.
- [x] Descriptor binding rules select in-memory, Fuseki, and Chroma provider
  implementations without changing the CML operation surface.

## Verification

- [x] Unit tests cover in-memory provider contracts.
- [x] Runtime tests cover `SemanticRetrieval` behavior through SPI.
- [x] CAR packaging succeeds with `sbt cozyBuildCAR`.
- [x] Final `sbt test cozyBuildCAR` evidence is recorded in `phase-2.md`.
