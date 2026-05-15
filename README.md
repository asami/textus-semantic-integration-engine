# Textus Semantic Integration Engine

Textus Semantic Integration Engine is a Cozy-generated CAR component for
knowledge-grounded retrieval. It is the CAR version of the former standalone
Semantic Integration Engine, with the component boundary defined in CML and the
current executable behavior supplied by handwritten Scala runtime code.

Component:
- artifact: `textus-semantic-integration-engine`
- package: `org.simplemodeling.textus.semanticintegration`
- version: `0.1.0-SNAPSHOT`

## Current CAR Baseline

The Phase 1 baseline exposes the `SemanticIntegrationEngine` component with
these services:

- `SemanticRetrieval`: register sources, index documents, query semantic
  context, explain entities, rebuild index state, and report runtime status.
- `Mcp`: MCP-facing initialize, tool listing, and tool call operations backed by
  the same retrieval runtime.
- `KnowledgeStoreAdmin`: administrative operation surface for future Fuseki and
  Chroma initialization/rebuild commands.

The current runtime is intentionally local and provider-neutral:

- graph: memory
- vector: memory
- embedding: lexical
- document input: direct source content

Fuseki, Chroma, external embedding services, legacy HTML indexing, and
descriptor-driven provider binding are Phase 2/3 work. They are not required for
the Phase 1 CAR baseline.

## Development Workflow

Use the normal Cozy/SBT workflow:

- `sbt cozyGenerate`
- `sbt compile`
- `sbt test`
- `sbt cozyBuildCAR`

The standard Phase 1 verification command is:

```sh
sbt test cozyBuildCAR
```

Generated Scala sources are written under
`target/scala-3.3.7/src_managed/main/scala`.

The CAR archive is produced under `target/` with the project artifact name and
version.

## Development Plan

Development state is tracked under `docs/phase/`.

- Phase 1: CAR Component Baseline
- Phase 2: Provider SPI and Descriptor Binding

The long-term strategy is documented in
`docs/strategy/semantic-integration-engine-development-strategy.md`.
