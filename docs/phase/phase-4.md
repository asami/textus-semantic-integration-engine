# Phase 4: Development/Demo Verification Surface

Stage Status:
- Current status: IN_PROGRESS
- Current step: Subphase 4.4 - replace legacy KS-14 MCP facade discovery with
  typed public operation calls (`P4-30`).
- Owner: Textus Semantic Integration Engine maintainers
- Update rule: Update this block when the active subphase changes, when an item
  in `phase-4-checklist.md` changes, or when verification evidence is added.
- Closure basis: This phase is DONE only when every item in
  `phase-4-checklist.md` is checked and final local, provider, packaged-CAR,
  test, and CAR-lint evidence is recorded in this document.

## Purpose

Turn the knowledge contracts completed in Phase 3 into repeatable development
and demo workflows without expanding the SIE public API.

Phase 4 must provide three distinct verification modes:

1. An external-service-free in-memory mode for the normal development loop.
2. A stores-only mode using Fuseki and Chroma-compatible services while CNCF
   runs on the local JVM.
3. A packaged-CAR full-stack mode that loads the generated CAR through CNCF.

The in-memory mode is the canonical first-success path. Provider and packaged
CAR modes add integration evidence but must not become prerequisites for normal
component development.

## Current State

Phase 3 is DONE. The repository has:

- a generated CAR and a provider-bound handwritten runtime;
- deterministic in-memory RDF and Vector DB providers;
- HTTP-backed Fuseki and Chroma provider behavior;
- typed public MCP operations for query, explain, status, BoK terminology, and
  CAR/SAR existence references;
- private knowledge-store administration operations;
- KS-14 stores-only and full-stack Docker assets;
- successful `sbt test cozyBuildCAR` evidence for 76 tests.

The local version and Web metadata drift found at Phase 4 entry is closed:

- `scripts/cncf-common.sh` no longer carries an unused CNCF version fallback or
  launcher-resolution path; `update-runtime-classpath.sh` resolves the runtime
  classpath through SBT and the `project.yaml`-backed build contract;
- the unrelated Notice `src/main/car/web/web.yaml` source was removed, and the
  generated CAR contains only the empty Web placeholder owned by packaging.

The deterministic fixture baseline is also established:

- `demo/knowledge-source/` contains one metadata-only manifest, three glossary
  terms, one CAR record, and one SAR record;
- component, MCP, and administration specs read that checked-in source instead
  of constructing equivalent JSON resources inside Scala;
- `scripts/demo/probe-bok-knowledge.py` ingests the same source through the
  private administration route and verifies exact, candidate, ambiguity, and
  no-match behavior through live public MCP;
- `scripts/demo/run-local-mcp-demo.sh` owns the in-memory server lifecycle,
  readiness wait, probe invocation, and deterministic cleanup.

The remaining development-surface gaps are:

- `docker/ks-14/scripts/run-ki10-smoke.sh` discovers and calls the former
  `Mcp.callTool` facade instead of the Phase 3 typed public MCP operations;
- provider degraded-state and packaged-CAR help/OpenAPI/MCP checks are not
  collected into one repeatable verification contract.

## Verification Modes

### In-Memory Local

Purpose: provide the fastest deterministic development and demo loop.

- starts CNCF with in-memory RDF and Vector DB providers;
- loads one checked-in metadata-only BoK KnowledgeSource through a private CNCF
  administration command, not through MCP;
- probes the live `/mcp` JSON-RPC route;
- requires no Docker, Fuseki, Chroma, or external network access;
- cleans up its server process and temporary output deterministically.

### Provider Stores-Only

Purpose: verify the provider boundary without packaging CNCF into Docker.

- starts Fuseki and the Chroma-compatible `sie-embedding` adapter through
  KS-14;
- runs CNCF on the local JVM;
- reuses the same BoK fixture and MCP probe as in-memory mode;
- verifies provider readiness, source-owned replacement, and observable
  degraded state.

### Packaged CAR Full-Stack

Purpose: verify the distributable artifact and CNCF loading boundary.

- builds the CAR and resolves it from the configured local warehouse;
- starts the KS-14 full stack;
- verifies component loading, status, BoK knowledge operations, help, manual,
  OpenAPI, and MCP routes;
- does not require public CAR publication during Phase 4.

## Execution Procedure

The checklist IDs below refer to `phase-4-checklist.md`. The checklist is the
authoritative progress ledger.

### Subphase 4.1: Verification Baseline

Focus: remove stale scaffold and version assumptions before adding new scripts.

Step 1 - align local metadata (`P4-03`, `P4-04`):

- remove the hard-coded CNCF `0.4.8-SNAPSHOT` fallback;
- obtain runtime identity from the `project.yaml`-backed Cozy/SBT metadata
  contract rather than adding another manually maintained version source;
- remove the unrelated Notice Web configuration and retain only SIE-owned Web
  behavior.

Step 2 - resolve scaffold ownership (`P4-05`):

- determine whether the stale script or Web output is generated by Cozy;
- when Cozy owns it, fix the Cozy scaffold and add regression coverage before
  aligning SIE;
- keep SIE-local behavior local when it is not a reusable scaffold concern.

### Subphase 4.2: Deterministic BoK Demo Fixture

Focus: establish one checked-in source of demo knowledge (`P4-10`, `P4-11`).

- add a metadata-only KnowledgeSource under `demo/knowledge-source/`;
- include two terms that demonstrate exact matching, semantic candidates,
  alias ambiguity, evidence, and no-match behavior;
- include one CAR and one SAR with stable identity, version, and evidence;
- make component specs consume the same fixture so demo and test contracts
  cannot drift;
- do not include rendered HTML or make HtmlIndexer part of default ingestion.

### Subphase 4.3: Local MCP Demo

Focus: provide one external-service-free first-success command (`P4-20` through
`P4-24`).

- add `scripts/demo/run-local-mcp-demo.sh` as the canonical entrypoint;
- start the local CNCF server on a configurable port and wait for readiness;
- ingest the demo fixture through the private generated CNCF administration
  operation;
- verify that `/mcp` lists exactly the seven Phase 3 read-only operations;
- verify terminology exact/candidate/ambiguity/no-match responses;
- verify CAR and SAR existence search and exact reference lookup;
- reject exposure of KnowledgeStoreAdmin, legacy `Mcp.callTool`, and detailed
  CBD operations;
- emit `SIE_MCP_DEMO_OK` only after every assertion succeeds.

### Subphase 4.4: Provider Integration Demo

Focus: align KS-14 with the typed MCP contract (`P4-30` through `P4-33`).

- replace legacy `Mcp.callTool` discovery in `run-ki10-smoke.sh` with direct
  typed MCP operations;
- reuse the local MCP probe in stores-only mode;
- verify ready Fuseki/Chroma provider status;
- verify a stopped or unreachable provider is reported as degraded without
  terminating the whole runtime;
- prove that metadata-only BoK ingestion does not invoke HtmlIndexer.

### Subphase 4.5: CAR and Runtime Verification

Focus: verify the artifact rather than only source execution (`P4-40` through
`P4-43`).

- verify CAR descriptor, generated ABI manifest, `component/main.jar`, and
  runtime compatibility metadata;
- verify the resolved CNCF runtime/classpath agrees with `project.yaml`;
- start the packaged CAR through the local warehouse full-stack path;
- probe `/help/SemanticIntegrationEngine`, `/man/SemanticIntegrationEngine`,
  `/openapi.json`, and `/mcp` using their correct protocols;
- either provide the source ABI baseline needed by Phase 4 verification or
  record the existing source-baseline warning as an explicit Phase 5 handoff.

### Subphase 4.6: Documentation and Closure

Focus: make every supported mode reproducible (`P4-50` through `P4-62`).

- make README lead with the in-memory first-success path;
- align the KS-14 README with typed MCP operations and all three modes;
- validate shell syntax and focused demo contracts;
- run local, stores-only, and packaged-CAR workflows;
- run final `sbt test cozyBuildCAR` and normal CAR lint;
- record commands, dates, test counts, CAR path, and remaining limitations in
  this document.

## Public MCP Contract Under Test

Phase 4 verifies but does not expand these operations:

- `SemanticIntegrationEngine.SemanticRetrieval.query`
- `SemanticIntegrationEngine.SemanticRetrieval.explain`
- `SemanticIntegrationEngine.SemanticRetrieval.status`
- `SemanticIntegrationEngine.SemanticRetrieval.searchTerms`
- `SemanticIntegrationEngine.SemanticRetrieval.explainTerm`
- `SemanticIntegrationEngine.SemanticRetrieval.searchComponentReferences`
- `SemanticIntegrationEngine.SemanticRetrieval.getComponentReference`

Knowledge ingestion, source registration, indexing, rebuild, provider
administration, HtmlIndexer, and the legacy MCP facade remain unavailable
through public MCP.

## Non-Goals

- Adding or changing the CML public operation contract.
- Publishing administration or ingestion operations through MCP.
- Returning CBD compatibility, dependency, operation, artifact, manual, or
  usage-guidance detail from SIE.
- Production scaling, retry, monitoring, or credential policy.
- Public CAR publication or standalone SIE migration guarantees.
- Broader Textus product composition.

Production hardening, public release readiness, and product integration remain
Phase 5 responsibilities.

## Verification Evidence

Planning evidence recorded on 2026-07-14 JST:

- Phase 3 is DONE with all checklist items checked.
- The final Phase 3 `sbt test cozyBuildCAR` run passed 76 tests and generated
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.
- Repository inspection identified the stale CNCF version fallback, Notice Web
  scaffold residue, legacy MCP smoke path, and missing reusable demo fixture
  recorded in Current State.
- Phase 4 implementation and live-runtime evidence remain open and are tracked
  exclusively by `phase-4-checklist.md`.

Subphase 4.1 local baseline evidence recorded on 2026-07-14 JST:

- `bash -n scripts/cncf-common.sh scripts/run-server.sh
  scripts/run-server-debug.sh scripts/update-runtime-classpath.sh` succeeded.
- `scripts/update-runtime-classpath.sh` regenerated
  `target/cncf.d/runtime-classpath.txt`; the resolved classpath contains
  `goldenport-cncf_3/0.5.1-SNAPSHOT` and no project-local fallback version is
  declared by the scripts.
- `sbt --batch test cozyBuildCAR` passed all 76 tests in 11 suites and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.
- CAR inspection found `abi-manifest.json`, `component-descriptor.json`,
  `component/main.jar`, and `web/.keep`; no Notice Web descriptor is packaged.
- Current Cozy source inspection confirmed that CAR script versions come from
  the same `CarDependencyVersions` used for project generation and that Web
  descriptors come from CML or scaffold parameters. No current Cozy template
  contains an SIE-specific `0.4.8-SNAPSHOT` or Notice setting. The removed
  values were historical SIE-local drift, so no Cozy source change is required.
- `P4-03` through `P4-05` are complete and Subphase 4.1 is closed.

Subphase 4.2 fixture evidence recorded on 2026-07-14 JST:

- `demo/knowledge-source/metadata/cncf/knowledge-source.json` declares one
  glossary resource and four CAR/SAR publication resources using the Phase 3
  metadata contract.
- The fixture contains exact Runtime grounding, two evidence-bearing Platform
  records with a shared alias and definition, a `textus-account` CAR, and a
  `textus-runtime` SAR. It contains no rendered HTML.
- Five `ComponentFactorySpec` setup paths use the same checked-in fixture for
  public JSON-RPC terminology and component references, compatibility MCP,
  and provider-backed administration ingestion.
- Focused `ComponentFactorySpec` validation passed 25 tests in 1 suite.
- `sbt --batch test cozyBuildCAR` passed all 76 tests in 11 suites and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.
- `CNCF_SERVER_PORT=19542 CNCF_HTTP_BASEURL=http://127.0.0.1:19542
  scripts/run-server.sh` started the in-memory development server, and
  `scripts/demo/probe-bok-knowledge.py --base-url http://127.0.0.1:19542`
  completed against that live server.
- The operator probe observed private ingestion of three terms and two
  components, exactly seven read-only public MCP tools, evidence-bearing exact
  and candidate Runtime results, two explicit Platform ambiguity results, and
  an explicit no-match. It emitted `SIE_BOK_FIXTURE_PROBE_OK`.
- `P4-10` and `P4-11` are complete. Subphase 4.2 is closed.

Subphase 4.3 local MCP evidence recorded on 2026-07-14 JST:

- `CNCF_SERVER_PORT=19543 scripts/demo/run-local-mcp-demo.sh` prepared the
  project-backed runtime classpath, forced in-memory RDF and Vector providers,
  started the owned CNCF server, waited for `/openapi.json`, and ran the shared
  BoK probe without Docker or external service access.
- The probe ingested through the generated private
  `KnowledgeStoreAdmin.ingestBokKnowledgeSource` REST route. Its exact seven
  public MCP tools excluded administration, the legacy MCP facade, and CBD
  detail operations.
- The command emitted `SIE_BOK_FIXTURE_PROBE_OK`, verified owned-server and
  temporary-directory cleanup, and only then emitted `SIE_MCP_DEMO_OK`.
  Independent post-run `lsof -nP -iTCP:19544 -sTCP:LISTEN` and
  `find /tmp -maxdepth 1 -name 'sie-local-mcp-demo.*' -print` checks found no
  listener or remaining runtime directory.
- `bash -n scripts/demo/run-local-mcp-demo.sh` succeeded. `shellcheck` was not
  available in the local environment.
- A second `CNCF_SERVER_PORT=19545 scripts/demo/run-local-mcp-demo.sh` run
  verified exact `signup` CAR search, exact `executeWorkflow` SAR search,
  versioned `textus-account:0.2.0` lookup, and explicit component no-match.
  CAR/SAR responses retained identity, version, rationale, and evidence while
  excluding CBD-owned capabilities and dependencies.
- `P4-20` through `P4-24` are complete. Subphase 4.3 is closed.

## Handoff

Phase 5 starts only after the Phase 4 checklist closes. It will use the
repeatable verification surfaces established here for product integration,
operational hardening, migration guidance, and release readiness.
