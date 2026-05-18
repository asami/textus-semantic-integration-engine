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

The default runtime is local and provider-neutral:

- graph: memory
- vector: memory
- embedding: lexical
- document input: direct source content

Provider-backed validation is available for KS-14:

- graph: Fuseki
- vector: Chroma through the `sie-embedding` adapter
- embedding: deterministic adapter-local similarity representation

Runtime provider selection is controlled with system properties or equivalent
environment variables:

- `textus.sie.rdf-db` / `TEXTUS_SIE_RDF_DB`
- `textus.sie.vector-db` / `TEXTUS_SIE_VECTOR_DB`
- `textus.sie.fuseki.endpoint` / `TEXTUS_SIE_FUSEKI_ENDPOINT`
- `textus.sie.fuseki.dataset` / `TEXTUS_SIE_FUSEKI_DATASET`
- `textus.sie.chroma.endpoint` / `TEXTUS_SIE_CHROMA_ENDPOINT`
- `textus.sie.chroma.collection` / `TEXTUS_SIE_CHROMA_COLLECTION`
- `textus.sie.provider.timeout-seconds` /
  `TEXTUS_SIE_PROVIDER_TIMEOUT_SECONDS`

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

## KS-14 Docker Validation

The KS-14 validation bundle starts only external stores. CNCF and `textus-sie`
continue to run on the local JVM.

```sh
docker/ks-14/scripts/start-stores.sh
docker/ks-14/scripts/check-stores.sh
docker/ks-14/scripts/import-vector-provider.sh
docker/ks-14/scripts/run-server-local.sh
```

The bundle uses:

- Fuseki on `http://127.0.0.1:9030/ds`
- `sie-embedding` on `http://127.0.0.1:8081`

Fuseki seed data is loaded by `init-fuseki` from
`docker/ks-14/seed/site.jsonld` and `docker/ks-14/seed/ontology.ttl`.
Vector seed data is loaded through the adapter API, not by editing Chroma files.

## Development Plan

Development state is tracked under `docs/phase/`.

- Phase 1: CAR Component Baseline
- Phase 2: Provider SPI and Descriptor Binding

The long-term strategy is documented in
`docs/strategy/semantic-integration-engine-development-strategy.md`.
