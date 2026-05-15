# Phase 1 Checklist

Phase: CAR Component Baseline

Closure condition:

- Every checklist item below is `[x]`.
- `docs/phase/phase-1.md` records final `sbt test cozyBuildCAR` evidence after
  the documentation changes are present.

## Component Boundary

- [x] CML model exists at
  `src/main/cozy/textus-semantic-integration-engine.cml`.
- [x] CML defines the `SemanticIntegrationEngine` component under
  `org.simplemodeling.textus.semanticintegration`.
- [x] `SemanticRetrieval` service defines `registerSource`, `indexDocument`,
  `query`, `explain`, `rebuild`, and `status`.
- [x] Provider-specific graph, vector, embedding, and document-fetch behavior is
  outside the CML operation surface.

## Generated and Handwritten Runtime

- [x] Cozy-generated Scala sources compile from the CML model.
- [x] Handwritten `ComponentFactory` supplies executable action calls for the
  generated `SemanticRetrieval` operations.
- [x] Handwritten runtime supports memory/lexical register, index, query,
  explain, rebuild, and status behavior.
- [x] The Phase 1 runtime does not depend on Fuseki, Chroma, OpenAI, or external
  provider services.

## Verification

- [x] `ComponentFactorySpec` verifies that the component exposes a primary
  factory.
- [x] `SemanticIntegrationRuntimeSpec` verifies source registration, indexing,
  search, and status behavior.
- [x] CAR packaging has produced
  `target/textus-semantic-integration-engine-0.1.0-SNAPSHOT.car`.
- [x] Final `sbt test cozyBuildCAR` evidence is recorded in `phase-1.md` after
  these docs are added.

## Documentation Alignment

- [x] `docs/strategy/semantic-integration-engine-development-strategy.md`
  records Phase 1 scope and completion state.
- [x] `docs/phase/phase-1.md` contains a Stage Status block and references this
  checklist as the closure basis.
- [x] `README.md` describes the implemented CAR baseline and current workflow.
- [x] Future Fuseki, Chroma, embedding, and legacy SIE provider integration is
  explicitly referenced as Phase 2/3 work rather than Phase 1 work.
