# Phase 1: CAR Component Baseline

Stage Status:
- Current status: DONE
- Owner: Textus Semantic Integration Engine maintainers
- Update rule: Update this block when the checklist in `phase-1-checklist.md`
  changes or when verification evidence is added.
- Closure basis: This phase is DONE only when every item in
  `phase-1-checklist.md` is checked.

## Purpose

Establish the initial CAR component baseline for Textus Semantic Integration
Engine.

The baseline should prove that the former standalone SIE capability can be
represented as a Cozy-generated CAR component with a stable operation surface,
an executable handwritten runtime, tests, and a buildable CAR archive.

## Work Items

- [x] CML component boundary and operation surface exist for
  `SemanticIntegrationEngine`.
- [x] Cozy-generated component surface compiles from the CML model.
- [x] Handwritten `ComponentFactory` overrides generated action calls for the
  `SemanticRetrieval` service.
- [x] Memory/lexical runtime supports register, index, query, explain, rebuild,
  and status behavior.
- [x] Runtime behavior has executable specification coverage.
- [x] CAR archive can be built with `sbt cozyBuildCAR`.
- [x] README describes the current CAR baseline instead of only the generated
  scaffold.
- [x] Legacy SIE provider integration policy is clearly referenced as Phase 2
  and Phase 3 work.
- [x] Final Phase 1 verification evidence is recorded after the docs are in
  place.

## Current State

The baseline implementation exists and has reached the shape needed for Phase
1. Repository documentation is aligned with the implemented CAR baseline, and
final verification evidence is recorded.

Current implemented surface:

- `registerSource`
- `indexDocument`
- `query`
- `explain`
- `rebuild`
- `status`

Current runtime profile:

- graph: memory
- vector: memory
- embedding: lexical
- document: direct source content

## Non-Goals

- Fuseki provider integration
- Chroma or external vector-store integration
- OpenAI or external embedding provider integration
- REST/MCP parity with the former standalone SIE server
- production deployment hardening

These are intentionally deferred to later phases and must not be treated as
unfinished Phase 1 work.

## Verification Evidence

Latest verification evidence:

- `sbt test cozyBuildCAR`
  - Completed: 2026-05-15 15:01:15 JST
  - Tests passed: `ComponentFactorySpec`,
    `SemanticIntegrationRuntimeSpec`
  - Total tests: 5 succeeded, 0 failed
  - CAR archive produced:
    `target/textus-semantic-integration-engine-0.1.0-SNAPSHOT.car`

Phase 1 is complete.

## Handoff

Phase 2 is the next active development focus:

1. Define the RDF DB and Vector DB SPI contracts.
2. Move the Phase 1 memory/lexical behavior behind in-memory providers.
3. Route `SemanticRetrieval` through provider contracts.
