status = active
scope = internal development strategy

# Semantic Integration Engine Development Strategy

## Purpose

- Provide a shared strategy for moving the former standalone Semantic
  Integration Engine into a Textus/CNCF CAR component.
- Keep phase boundaries explicit so CAR component work, provider integration,
  and verification work do not blur together.
- Record how generated Cozy/CAR surfaces and handwritten runtime work fit into
  one roadmap.
- Keep current execution state in `docs/phase/`; this strategy is a roadmap,
  not the progress ledger.

## Development Philosophy

- Component boundary first.
- Provider behavior outside the CML operation surface.
- Generated surface with handwritten reference runtime.
- Descriptor-driven provider binding.
- `SemanticRetrieval` depends on RDF DB and Vector DB SPI contracts, not on
  concrete databases.
- Fuseki and Chroma are provider implementations and must stay outside the CML
  operation surface.
- In-memory providers are maintained for connection tests, baseline runtime
  behavior, and provider contract coverage.
- Legacy SIE providers integrated in stages, not copied wholesale into the
  baseline.

## Strategic Role

This repository is the CAR implementation vehicle for the Textus Semantic
Integration Engine.

The original SIE was a standalone hybrid semantic-vector retrieval engine with
REST/MCP surfaces and concrete providers such as Fuseki, Chroma, and embedding
services. This repository reframes that capability as a CNCF component:

- CML defines the component boundary and operation surface.
- Cozy generates the component, entity, and operation scaffolding.
- Handwritten runtime code supplies executable behavior.
- Provider-specific graph, vector, embedding, and document-fetch behavior stays
  outside the CML contract and is introduced through later binding work.

The near-term goal is not to reproduce every legacy deployment concern at once.
The goal is to establish a stable CAR baseline, then incrementally reconnect the
legacy SIE provider capabilities through explicit phases.

## Phase Overview

### Phase 1: CAR Component Baseline

**Goal**
Establish the generated/handwritten CAR component baseline.

**Scope**
- CML component boundary and operation surface
- Cozy-generated component and entity surface
- handwritten `ComponentFactory` action-call bridge
- memory/lexical runtime for register, index, query, explain, rebuild, and
  status behavior
- test and CAR packaging verification
- README/docs alignment with the baseline state

**Non-goals**
- Fuseki, Chroma, OpenAI, or legacy provider integration
- descriptor-driven provider selection as the main runtime path
- REST/MCP endpoint parity with the former standalone service

**Status**
Done.

**Artifact**
- `docs/phase/phase-1.md`

### Phase 2: Provider SPI and Descriptor Binding

**Goal**
Introduce provider extension points and descriptor-driven runtime selection.

**Scope**
- RDF DB SPI for graph lookup, concept search, entity explanation, and provider
  health
- Vector DB SPI for collection management, document/chunk upsert, semantic
  search, rebuild behavior, and provider health
- Fuseki provider as the RDF DB implementation
- Chroma provider as the Vector DB implementation
- `InMemoryRdfDbProvider` and `InMemoryVectorDbProvider` for connection tests,
  baseline fallback behavior, and provider contract coverage
- `SemanticRetrieval` query, explain, and status behavior routed through the RDF
  DB and Vector DB SPI contracts
- descriptor binding rules for provider selection
- fallback to the Phase 1 memory/lexical runtime
- integration coverage for provider selection and missing-provider failures

**Non-goals**
- full legacy provider data-ingest and indexing parity
- carrying over the legacy `HtmlIndexer`, RDF ingest, Chroma ingest, or
  embedding pipeline as product behavior
- production deployment hardening

**Status**
Done.

**Artifact**
- `docs/phase/phase-2.md`

### Phase 3: Legacy SIE Provider Integration

**Goal**
Reconnect the former standalone SIE provider capabilities behind the CAR
runtime boundary.

**Scope**
- legacy SIE Fuseki data-loading and RDF ingest behavior behind the RDF DB SPI
- legacy SIE Chroma data-loading and HTML indexing behavior behind the Vector
  DB SPI
- embedding service integration
- source/document fetch and indexing behavior carried forward from legacy SIE
- compatibility checks against representative legacy queries
- preservation of the Phase 2 provider boundary while migrating legacy behavior

**Non-goals**
- changing the CML operation surface unless Phase 2 reveals a concrete gap
- wholesale copying of the former standalone SIE runtime into the CAR baseline
- product-facing demo polish

**Status**
Current, next focus.

**Artifact**
- `docs/phase/phase-3.md`

### Phase 4: Development/Demo Verification Surface

**Goal**
Make the CAR component easy to run, inspect, and verify in development and demo
environments.

**Scope**
- local scripts and documented verification flow
- repeatable demo data and query examples
- CAR packaging and runtime classpath checks
- operator-facing status and failure visibility

**Non-goals**
- production scaling policy
- broader Textus product integration

**Status**
Future.

**Artifact**
- `docs/phase/phase-4.md`

### Phase 5: Product Integration and Runtime Hardening

**Goal**
Prepare the component for broader Textus integration and stable runtime use.

**Scope**
- product-level composition with related Textus components
- operational hardening for provider failures and degraded modes
- compatibility and migration guidance from standalone SIE deployments
- release-readiness validation

**Non-goals**
- exploratory provider experiments not promoted from earlier phases

**Status**
Future.

**Artifact**
- `docs/phase/phase-5.md`

## Current Priority

The current active development focus is Phase 3: Legacy SIE Provider
Integration.

Phase 1 and Phase 2 are complete. The next capability work has moved to Phase
3 because:

- the repository has been generated as a Cozy CAR project
- the CML operation surface exists
- the handwritten runtime is now provider-bound
- test and CAR packaging verification have run successfully
- RDF DB and Vector DB SPI contracts exist
- in-memory provider contracts preserve the local baseline
- Fuseki and Chroma provider implementation boundaries exist

The active Phase 3 slice is:

1. implement real Fuseki RDF DB provider behavior behind the RDF DB SPI
2. implement real Chroma Vector DB provider behavior behind the Vector DB SPI
3. move legacy SIE data loading, HTML indexing, and embedding behavior behind
   the provider boundary

The Phase 1 and Phase 2 runtime scopes are closed and should not be expanded
outside their recorded boundaries.
