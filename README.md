# Textus Semantic Integration Engine

Textus Semantic Integration Engine is a Cozy-generated CAR component for
knowledge-grounded retrieval. It is the CAR version of the former standalone
Semantic Integration Engine, with the component boundary defined in CML and the
current executable behavior supplied by handwritten Scala runtime code.

Component:
- artifact: `textus-semantic-integration-engine`
- package: `org.simplemodeling.textus.semanticintegration`
- version: `0.1.1-SNAPSHOT`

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

## CAR Registration Preparation

`project.yaml` defines the CAR publication metadata and dependency manifest for
standard repository registration. The `provided` dependency versions in
`project.yaml` must use released runtime versions before distribution.

This repository resolves `sbt-cozy 0.1.7` from the SimpleModeling Maven
repository because lightweight CAR generation depends on
`include_dependencies=false`.

Local operator settings such as warehouse and publication output paths belong in
`.cozy/config.yaml`. That directory is intentionally ignored by Git.

Preparation checks:

```sh
sbt test cozyBuildCAR
jar tf target/textus-semantic-integration-engine-*.car | sort
```

The normal CAR should not include bundled dependency jars. Runtime libraries are
declared in the CAR dependency manifest and resolved by CNCF through the shared
dependency pool.

Publish the CAR in this order:

```sh
sbt cozyPublishProject
sbt cozyDistributeCAR
sbt cozyIndexWarehouse
```

`cozyPublishProject` writes the publication bundle metadata,
`cozyDistributeCAR` copies the CAR into the configured warehouse, and
`cozyIndexWarehouse` indexes the warehouse after both inputs exist. Running
`cozyIndexWarehouse` first fails because the publication bundle has not been
registered yet.

After the CAR is published, validate it with the Docker full-stack flow below.

## KS-14 Docker Validation

The KS-14 validation bundle can start only external stores, or start the full
stack including CNCF through the `textus` launcher.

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

For CAR-based validation with CNCF also running in Docker:

```sh
docker/ks-14/scripts/start-full-stack.sh
docker/ks-14/scripts/check-cncf-server.sh
docker/ks-14/scripts/run-car-status.sh
docker/ks-14/scripts/run-car-query.sh "KnowledgeSpace"
```

Before public CAR registration, the full-stack compose file mounts
`/Users/asami/src/maven-repository` as `/warehouse` and resolves the CAR from
that local repository first. Set `TEXTUS_SIE_WAREHOUSE` to use another
warehouse. After registration, the same setup can resolve from
`https://www.simplemodeling.org/repository/car`.

## Development Plan

Development state is tracked under `docs/phase/`.

- Phase 1: CAR Component Baseline
- Phase 2: Provider SPI and Descriptor Binding

The long-term strategy is documented in
`docs/strategy/semantic-integration-engine-development-strategy.md`.
