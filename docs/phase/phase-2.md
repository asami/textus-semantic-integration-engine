# Phase 2: Provider SPI and Descriptor Binding

Stage Status:
- Current status: DONE
- Owner: Textus Semantic Integration Engine maintainers
- Update rule: Update this block when the checklist in
  `phase-2-checklist.md` changes or when verification evidence is added.
- Closure basis: This phase is DONE only when every item in
  `phase-2-checklist.md` is checked.

## Purpose

Introduce provider extension points for the Textus Semantic Integration Engine
so `SemanticRetrieval` can run against RDF DB and Vector DB contracts instead of
directly depending on concrete stores.

This phase starts the transition from the Phase 1 memory/lexical baseline to a
provider-bound runtime. The first provider targets are Fuseki for RDF DB,
Chroma for Vector DB, and in-memory providers for connection tests, local
baseline behavior, and provider contract coverage.

## Work Items

- [x] RDF DB SPI exists for graph lookup, concept search, entity explanation,
  and provider health.
- [x] Vector DB SPI exists for collection management, document/chunk upsert,
  semantic search, rebuild behavior, and provider health.
- [x] In-memory RDF DB provider supports connection tests and contract
  coverage.
- [x] In-memory Vector DB provider supports connection tests and contract
  coverage.
- [x] `SemanticRetrieval.query`, `SemanticRetrieval.explain`, and
  `SemanticRetrieval.status` use RDF DB and Vector DB SPI contracts.
- [x] Fuseki provider exists as the RDF DB implementation boundary.
- [x] Chroma provider exists as the Vector DB implementation boundary.
- [x] Descriptor binding rules select RDF DB and Vector DB providers.
- [x] Missing or unavailable providers are visible through status and covered
  by tests.
- [x] `sbt test cozyBuildCAR` evidence is recorded after Phase 2 docs and SPI
  work are in place.

## Current State

Phase 2 is complete.

Runtime profile entering this phase:

- graph: memory
- vector: memory
- embedding: lexical
- provider selection: handwritten runtime construction

Completed runtime profile:

- graph: RDF DB SPI
- vector: Vector DB SPI
- embedding: unchanged unless needed for Vector DB contract tests
- provider selection: provider factory choice with in-memory fallback and
  Fuseki/Chroma implementation boundaries

## Non-Goals

- Full legacy SIE data-ingest parity
- Product hardening for production Fuseki or Chroma deployments
- Moving legacy `HtmlIndexer`, RDF ingest, Chroma ingest, or embedding pipeline
  into product behavior
- Changing the CML service surface unless implementation reveals a concrete
  provider binding gap

These items belong to Phase 3 or later unless Phase 2 discovers that the
provider SPI cannot be validated without a smaller prerequisite change.

## Verification Evidence

Latest verification evidence:

- `sbt test cozyBuildCAR`
  - Completed: 2026-05-15 17:10:11 JST
  - Tests passed: `ComponentFactorySpec`,
    `SemanticIntegrationRuntimeSpec`, `SemanticProviderSpec`
  - Total tests: 14 succeeded, 0 failed
  - CAR archive produced:
    `target/textus-semantic-integration-engine-0.1.0-SNAPSHOT.car`

Phase 2 is complete.

## Handoff

Phase 3 is the next active development focus:

1. Implement real Fuseki RDF DB provider behavior behind the RDF DB SPI.
2. Implement real Chroma Vector DB provider behavior behind the Vector DB SPI.
3. Move legacy SIE ingest/indexing behavior behind the provider boundary.
