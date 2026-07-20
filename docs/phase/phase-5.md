# Phase 5: Product Integration and Runtime Hardening

Stage Status:
- Current status: DONE
- Current step: Phase closed. Public CAR publication is deferred to the
  post-Phase-5 release track by explicit owner decision.
- Owner: Textus Semantic Integration Engine maintainers
- Update rule: Update this block when the Phase 4.5 gate changes, when the active
  subphase changes, when an item in `phase-5-checklist.md` changes, or when
  verification evidence is added.
- Closure basis: This phase is DONE only when every item in
  `phase-5-checklist.md` is checked and final ABI, composition, hardening,
  migration, and release-readiness or explicitly deferred-release evidence is
  recorded in this document.

## Purpose

Move SIE from a verified development CAR to a component that can participate in
broader Textus products, tolerate production-shaped provider failures, support
standalone SIE migration decisions, and pass release-readiness gates.

Phase 5 does not start implementation until the Phase 4.5 operational smoke
trial closes. Smoke findings may reorder the work below or add concrete items,
but they must not silently remove the strategic outcomes.

## Entry Gate

Implementation begins only when:

- every Phase 4.5 checklist item is checked;
- the final smoke report has no unresolved `P0` or `P1` finding;
- every remaining finding has an owner and destination;
- this phase checklist has been reconciled with actual-use evidence;
- the SIE/CBD Support knowledge-ownership boundary remains explicit.

## Development Principles

- CML/model metadata is the public-contract source of truth.
- Generated ABI, OpenAPI, Help, MCP, and runtime definitions must not become
  separately hand-maintained contracts.
- SIE owns terminology, semantic relationships, and CAR/SAR existence
  references; `textus-cbd-support` owns detailed component discovery and usage.
- Provider behavior remains behind RDF DB and Vector DB SPI contracts.
- Administration, ingestion, and HtmlIndexer remain unavailable through public
  MCP unless a later explicit product decision changes the contract.
- Release publication is an explicit operator action after readiness, not an
  automatic consequence of phase completion.

## Subphase 5.1: Canonical Full-Surface CAR ABI

### Goal

Generate the current CAR ABI from the same Cozy model that generates component,
service, operation, and entity code.

### Scope

- extend Cozy generation to emit operation signatures, request/response types,
  entity fields, and dependency ranges;
- pass the generated current manifest through sbt-cozy packaging;
- write `target/cozy/abi-manifest.json` as the project-lint input;
- embed byte-equivalent content at CAR root;
- retain released manifests under
  `src/main/car/<version>/abi-manifest.json` for SemVer comparison;
- reject stale coordinates and incompatible release changes;
- remove missing-current and skeletal-surface lint warnings.

SIE is the integration driver. Reusable generation belongs in Cozy/sbt-cozy;
SIE must not hand-author a duplicate manifest.

## Subphase 5.2: Textus Product Composition

### Goal

Prove that SIE participates correctly with related Textus CARs in a
multi-main-component SAR.

### Scope

- compose SIE and `textus-cbd-support` as distinct main components;
- let CNCF aggregate their MCP-ready operations through the SAR `/mcp` route;
- verify stable tool identity, collision handling, and service/operation policy;
- verify CAR/SAR configuration can disable allowed MCP operations but cannot
  broaden deny-by-default publication;
- preserve SIE reference-only output and CBD Support detail ownership;
- verify one design flow from terminology grounding through component reference
  discovery to detailed CBD usage guidance.

## Subphase 5.3: Runtime and Provider Hardening

### Goal

Make Fuseki, Chroma, embedding, and source access behavior predictable under
production-shaped failure and load.

### Scope

- timeout, retry, backoff, and circuit-breaker policies;
- ready/degraded/unavailable semantics and recovery transitions;
- source-owned dataset replacement, partial-failure recovery, and idempotency;
- startup, readiness, liveness, and dependency diagnostics;
- credential, secret, outbound-origin, and TLS policy;
- structured logging, metrics, CallTree/diagnostic correlation, and sensitive
  data handling;
- bounded query, chunking, rebuild, capacity, and production embedding
  configuration;
- operational procedures for provider maintenance and cleanup ownership.

## Subphase 5.4: Standalone SIE Migration

### Goal

Give operators an explicit migration path without claiming unsupported API or
response compatibility.

### Scope

- map former REST/MCP operations to CAR operations or explicit removals;
- document Fuseki graph and Chroma collection identity migration;
- document new RDF ingest, Vector ingest, and HtmlIndexer administration paths;
- convert configuration, provider credentials, and runtime startup procedures;
- define staged rollout, coexistence, validation, rollback, and cleanup;
- state breaking changes and the absence of standalone query-response parity.

## Subphase 5.5: Release Readiness

### Goal

Prove that the component and its declared dependency/runtime contracts are ready
for an explicit release decision.

### Scope

- audit SNAPSHOT dependencies and runtime compatibility ranges;
- run strict CAR lint and ABI compatibility checks;
- rerun complete tests, CAR build, all three Phase 4 runtime modes, and the
  Phase 5 multi-component composition workflow;
- verify reference manual, user guide, Help, Manual, OpenAPI, MCP, descriptors,
  catalog metadata, and migration guidance;
- run CAR publish-readiness without publishing;
- record residual warnings and any first-release ABI baseline allowance.

## Cross-Repository Boundary

- SIE owns component integration evidence and SIE-specific runtime behavior.
- Cozy owns reusable CML/model-to-ABI generation.
- sbt-cozy owns the SBT-to-Cozy packaging bridge and generated ABI input.
- CNCF owns SAR composition and aggregate `/mcp` projection behavior.
- `textus-cbd-support` owns detailed CBD search and usage guidance.

Each repository remains an independent commit and validation unit.

## Non-Goals

- Experimental providers not promoted by smoke evidence.
- Moving CBD detail into SIE or copying SIE knowledge into CBD storage.
- Publishing administration or ingestion operations through MCP.
- Exact standalone query response compatibility.
- Automatic public CAR publication.

## Verification Plan

- Cozy and sbt-cozy focused ABI generation/bridge specs.
- SIE ABI byte-equivalence, operation/entity/dependency, and SemVer fixtures.
- Multi-main-component SAR MCP projection and end-to-end design-flow checks.
- Provider timeout, partial update, degradation, recovery, and security tests.
- Migration dry run against representative standalone datasets/configuration.
- `sbt test cozyBuildCAR`, three Phase 4 runtime modes, strict CAR lint, ABI
  compatibility lint, and CAR publish-readiness.

## Planning Evidence

Composition revalidation evidence recorded on 2026-07-17 JST:

- The current SIE CAR and CBD Support CAR build successfully as
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car` and
  `../textus-cbd-support/target/textus-cbd-support-0.1.0-SNAPSHOT.car`.
- The representative SAR script now passes `--textus.subsystem` before the
  `server` command, so CNCF resolves the temporary SAR descriptor before it
  discovers its component artifacts. Descriptor MCP policy now applies to both
  CARs instead of only the SIE artifact selected through the later bootstrap
  path.
- The full policy matrix, invoked with
  `CNCF_RUNTIME_DEV_DIR=/Users/asami/src/dev2025/cloud-native-component-framework`,
  passed: baseline `12/7`, global disable `0/0`, SIE service disable `12/0`,
  and status-operation disable `11/6` CBD/SIE tools. It also passed the 15
  non-public tool denials, source-aware ownership evidence, terminology-to-CBD
  design flow, stable tool identity, and runtime compatibility declaration.
- The normal `cncf --runtime 0.5.1-SNAPSHOT` resolution currently reports the
  0.5.0 runtime descriptor and fails MCP calls with a missing
  `UnitOfWork$` class. The local CNCF development runtime avoids that
  resolution failure. After restoring its generated Information CML sources
  with `sbt --batch generateInformationCmlModel`, its
  `GenericSubsystemFactorySpec` passed all eight tests.
- `sbt --batch test cozyBuildCAR` passed 172 tests in 30 suites and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`. Together
  with the existing three Phase 4 runtime-mode records and the successful
  four-profile SAR matrix, this completes `P5-52`.

Planning evidence recorded on 2026-07-14 JST:

- Phase 4 is DONE and records the canonical ABI generation handoff.
- The current embedded ABI contains component identity but empty operation,
  entity, and dependency surfaces.
- Cozy currently generates the fallback packager ABI with an empty operation
  array, while sbt-cozy does not pass the CML model as a full ABI input.
- Phase 4.5 is the active operational smoke trial. No Phase 5 implementation
  item is complete until its final findings are reconciled here.

Entry-gate evidence recorded on 2026-07-15 JST:

- Phase 4.5 is DONE with 20 accepted component-design sessions, audited CNCF
  execution-calendar evidence through 2026-07-28, five consecutive execution
  business days without a new P0/P1, and final three-mode/test/build/lint
  evidence.
- Open P2 findings remain assigned: `SMOKE-003` to CNCF/P5-22,
  `SMOKE-004` to the CBD Support backlog, `SMOKE-005` to the Cozy BoK producer
  backlog and P5-23/P5-24 consumers, and `SMOKE-008` to P5-31/P5-35.
- The normal CAR lint residual `abi.manifest.missing` warning is the planned
  Subphase 5.1 driver (`P5-10` through `P5-14`).
- Phase 5 implementation has not started. Entry completion only establishes
  that an explicit future instruction may start Subphase 5.1.

Start evidence recorded on 2026-07-15 JST:

- The explicit Phase 5 completion instruction was accepted after the Phase 4.5
  closure checkpoint passed review, normal CAR lint, and the 81-test SIE suite.
- Phase 5 is `IN_PROGRESS`. Subphase 5.1 owns the first implementation slice;
  no `P5-10` through `P5-14` completion is claimed by this status transition.

Subphase 5.1 evidence recorded on 2026-07-15 JST:

- Cozy commit `ae5ea72` derives CAR ABI operation signatures and entity
  identities from generated `cozy.cml.model-metadata.v1` documents, rejects
  missing or incompatible canonical metadata for CML CARs, and does not parse
  generated Scala or require handwritten SIE ABI JSON.
- sbt-cozy commit `4799ff4` preserves one or several generated model metadata
  documents as deterministic CAR packaging side outputs.
- `sbt --batch "testOnly cozy.CozyArchivePackagerSpec"` passed 30 tests in the
  Cozy repository.
- `sbt --batch "testOnly org.goldenport.cozy.CozyDelegatedGeneratorSpec"`
  passed 14 tests in the sbt-cozy repository.
- At this checkpoint, the evidence completed `P5-10` only. SIE still used
  sbt-cozy `0.1.14`, and its CAR remained skeletal until the
  `0.1.15-SNAPSHOT` bridge was adopted and `P5-11` / `P5-12` verification
  passed.

SIE bridge evidence recorded on 2026-07-15 JST:

- SIE adopted sbt-cozy `0.1.15-SNAPSHOT` while retaining Cozy runtime
  `0.3.0-SNAPSHOT` as the canonical generator selected by `project.yaml`.
- A clean `sbt --batch clean cozyGenerate cozyBuildCar` generated 27 Scala
  sources, `target/cozy/model-metadata.json`,
  `target/cozy/abi-manifest.json`, and the SIE CAR.
- `scripts/verify-car-runtime.sh` rebuilt the CAR and proved that the generated
  sidecar is byte-equivalent to the CAR's top-level `abi-manifest.json`, all 19
  operation signatures match the canonical CML model metadata, the component
  descriptor and main JAR are present, and the CNCF/Scala runtime classpath
  matches `project.yaml`.
- The 3,542-byte ABI sidecar has SHA-256
  `67c7d2a3f82a57ec23966d54ec53c95bfecdba0fa0d566182f108cac117155f4`.
- At this checkpoint, the evidence completed `P5-12`; `P5-11` remained open
  because the canonical metadata and ABI did not yet carry service ownership,
  entity and request/response fields, or dependency ranges.

Full-surface ABI evidence recorded on 2026-07-15 JST:

- Cozy's canonical `cozy.cml.model-metadata.v1` producer now preserves
  datatype, entity, command, query, and value field name/type/multiplicity/
  required contracts. CAR ABI generation projects named services,
  service-qualified operations, all request/response/value types, entity
  fields, and component ABI dependency ranges without parsing generated Scala.
- `packaging.car.abi.dependencies` in `project.yaml` is the canonical component
  dependency-range source. SIE declares an explicit empty dependency set;
  Maven/JVM dependencies such as jsoup remain separate from the CAR ABI.
- Cozy scaffold output now includes the explicit empty ABI dependency
  declaration. Focused Cozy executable specifications for model metadata, CAR
  packaging, and scaffold generation passed 47 tests.
- A source-delegated clean `cozyGenerate cozyBuildCar` produced 27 generated
  Scala sources and a byte-equivalent 43,708-byte ABI sidecar. Direct verifier
  execution proved 4 services, 19 service-qualified operations, 73 model
  types, 235 fields, 1,022 main-JAR entries, and exact CNCF/Scala classpath
  agreement. The ABI SHA-256 is
  `856bd5dab09676016dab47eff63469dc0d91961d30a350f1402db6b873fc68d1`.
- The verifier executable specification passed 10 tests. Normal CAR lint
  reported neither `abi.manifest.missing` nor skeletal-surface warnings. The
  remaining `abi.baseline.missing` warning is the documented first-release
  allowance owned by `P5-13`; the development-only sbt-cozy SNAPSHOT warning is
  owned by release readiness.
- This evidence completes `P5-11` and `P5-14`. It does not complete `P5-13`,
  publish Cozy/sbt-cozy/CAR artifacts, or claim release readiness.

Released-baseline compatibility evidence recorded on 2026-07-15 JST:

- Cozy ABI lint now compares service-qualified operation identities, services,
  all generated request/response/value types, field type/multiplicity/required
  contracts, entities, components, and component dependency ranges. Patch,
  minor, and major policy therefore operates on the same full surface generated
  for the CAR.
- Automatic baseline discovery selects the nearest lower retained SemVer
  manifest under `src/main/car/<version>/abi-manifest.json`. SemVer prerelease
  identifiers use
  numeric and lexical precedence, final releases follow prereleases at the same
  core version, and `SNAPSHOT` directories remain ineligible as released
  baselines. Baselines for another CAR and directory/manifest version mismatches
  fail before compatibility policy is applied.
- The isolated Cozy executable specification
  `sbt --batch "testOnly cozy.lint.CozyCarAbiLintSpec"` passed 25 tests,
  including retained release-candidate selection, final/prerelease ordering,
  same-name operations in distinct services, and type-field multiplicity
  changes. Legacy fields without explicit multiplicity normalize to their
  historical required/optional defaults, and dependency-range changes are
  reported once at the applicable version-policy level.
- The complete isolated Cozy suite passed 537 tests across 43 suites after the
  full-surface comparison change.
- The updated Cozy CLI ran strict ABI lint against SIE's generated 43,708-byte
  full-surface manifest and an exact synthetic `0.1.0` explicit baseline
  fixture. It returned only `OK abi.manifest`, proving that the actual SIE
  surface is accepted by the new comparison path; retained-path discovery is
  covered by the Cozy executable specification.
- No fabricated SIE release baseline was committed. The exact generated and
  CAR-embedded manifest is retained only after an actual release; until then,
  `abi.baseline.missing` remains the documented first-release allowance.
- This evidence completes `P5-13` and Subphase 5.1. It does not publish Cozy or
  the SIE CAR. The next implementation boundary is Subphase 5.2 `P5-20`.

Textus product composition evidence recorded on 2026-07-15 JST:

- The canonical representative SAR descriptor at
  `../textus-cbd-support/examples/cbd-sie-sar/subsystem-descriptor.yaml` loads
  `org.textus.car:textus-cbd-support:0.1.0-SNAPSHOT` and
  `org.textus.car:textus-semantic-integration-engine:0.2.0-SNAPSHOT` as two
  distinct main components.
- `scripts/phase5/check-cbd-sie-composition.sh` delegates to the CBD Support
  representative SAR check's focused `baseline` profile. It rebuilt both
  current CARs, assembled the SAR, and started owned loopback fixture and CNCF
  servers against CNCF `0.5.1-SNAPSHOT`.
- The shared JSON-RPC `/mcp` route exposed six CBD Support read tools and seven
  SIE read tools, with zero administration or unexpected tools. The executable
  gate emitted `CBD_SIE_SAR_MCP_OK` and
  `CBD_SIE_SAR_PROFILE_OK profile=baseline`.
- The source-aware probe kept catalog `1.0.0` and working-directory
  `1.1.0-SNAPSHOT` observations under CBD Support while semantic architecture
  evidence remained under SIE. It retained bounded conflict provenance and
  emitted `CBD_SIE_SOURCE_AWARE_OK`.
- This evidence completes `P5-20` only. Stable identity and deterministic
  collision handling remain `P5-21`. The complete policy matrix, including the
  currently failing `global-disabled` runtime profile, remains `P5-22` and is
  not hidden by the focused composition gate.

MCP tool identity evidence recorded on 2026-07-15 JST:

- CNCF defines the stable identity as the exact
  `<component>.<service>.<operation>` tuple, sorts the aggregate primary-
  participant catalog lexically, and validates duplicate identities through
  `Consequence.stateConflict` before publication.
- A collision between two named primary instances does not select a hidden
  winner or synthesize a suffix. JSON-RPC `tools/list` and `tools/call` both
  fail closed with `-32603` until the conflict is removed.
- CNCF focused executable specifications for `McpToolCatalogSpec`,
  `McpJsonRpcAdapterSpec`, and `McpProjectorSpec` passed 14 tests across three
  suites. They cover declaration-order independence, deterministic conflict
  reporting, discovery/invocation failure, and existing projection behavior.
- The representative SAR gate ran against the current CNCF development runtime
  from revision `39d4d56f809f4f7b1f090c4aae7296c6a50eada0` with the P5-21
  worktree changes. It rebuilt both CARs and exposed exactly six CBD Support
  and seven SIE tools in lexical order with no duplicate identity, emitting
  `tool_identity_order=stable collisions=none`, `CBD_SIE_SAR_MCP_OK`, and
  `CBD_SIE_SOURCE_AWARE_OK`.
- This evidence completes `P5-21`. Publication narrowing and the outstanding
  `global-disabled` profile startup failure remain `P5-22`.

MCP publication-policy evidence recorded on 2026-07-15 JST:

- The representative SAR gate ran the baseline, global-disabled,
  SIE-service-disabled, and operation-disabled descriptors against an isolated
  CNCF `0.5.1-SNAPSHOT` development runtime built from revision `0210de7b` with
  the active `simplemodeling-model 0.1.8-SNAPSHOT` dependency selection.
- The four profiles exposed exactly `6 + 7`, `0 + 0`, `6 + 0`, and `5 + 6`
  CBD Support and SIE read tools respectively. Each exposed catalog remained a
  lexically ordered subset of the component-declared baseline.
- Every profile rejected all 13 non-public administration, ingestion, rebuild,
  import, and legacy-facade operation identities with JSON-RPC `-32602`.
  Profile-specific disabled read operations were rejected by the same
  fail-closed invocation path.
- The gate rebuilt both CARs, retained component-local dependency validation,
  preserved source ownership in the baseline flow, and emitted
  `CBD_SIE_SAR_POLICY_MATRIX_OK`.
- The shared CNCF checkout had concurrent unstaged Phase 31 output in its
  `target` directory and produced launcher class-not-found failures between
  profile restarts. Repeating the matrix with the isolated, fully tested P5-21
  runtime removed that environment conflict without changing the policy under
  test.
- This evidence completes `P5-22`. The next item is `P5-23`, the live design
  flow from SIE terminology grounding and component reference discovery to CBD
  Support component detail and usage evidence.

Live component-design flow evidence recorded on 2026-07-15 JST:

- The representative BoK fixture now publishes the curated
  `architecture:runtime` term and an existence-only
  `org.textus:textus-runtime:car@1.0.0` component reference. The independent
  CBD catalog publishes the same exact identity with
  `RuntimeInspection.inspectRuntime` model metadata.
- The baseline SAR flow called SIE `searchTerms` and `explainTerm`, retained the
  exact term definition and BoK evidence URI, then called
  `searchComponentReferences` and `getComponentReference` to establish the
  exact CAR identity. The SIE handoff contained no operation, dependency, or
  runtime-compatibility detail.
- The exact SIE identity was passed to CBD Support `getComponent` and
  `getUsage`. CBD selected `fixture-catalog` version `1.0.0`, returned the
  observed `RuntimeInspection.inspectRuntime` operation, and produced both an
  attributable observed fact and deterministic intent inference.
- The executable probe emitted `CBD_SIE_DESIGN_FLOW_OK`. The complete
  representative SAR gate also reran all four publication profiles and emitted
  `CBD_SIE_SAR_POLICY_MATRIX_OK`, so the new fixture did not weaken `P5-22`.
- This evidence completes `P5-23`. The next item is `P5-24`, proving that SIE
  remains reference-only for CAR/SAR data while CBD Support remains usable
  without copying SIE internal storage.

Reference-only and independent-CBD evidence recorded on 2026-07-15 JST:

- The live SIE-to-CBD design probe now treats the CML component-reference
  handoff fields as an allowlist. Both `searchComponentReferences` results and
  `getComponentReference` responses fail the gate if they contain a field
  outside source/catalog identity, component coordinates/title, or evidence
  URI; operation, dependency, runtime, usage, and other CBD-owned detail cannot
  pass unnoticed.
- The strengthened two-main-component baseline rebuilt both CARs against the
  isolated CNCF `0.5.1-SNAPSHOT` runtime and emitted
  `CBD_SIE_DESIGN_FLOW_OK`. It retained the exact
  `org.textus:textus-runtime:car@1.0.0` handoff and obtained
  `RuntimeInspection.inspectRuntime` detail only from CBD Support.
- CBD Support's `scripts/check-cbd-standalone.sh` built a separate
  one-main-component SAR containing only the CBD CAR. The lifecycle explicitly
  removed SIE BoK route and general BoK environment, supplied empty temporary
  development/local/cache roots, and did not load an SIE CAR or provider.
- The standalone live `/mcp` route exposed exactly six CBD retrieval tools and
  zero SIE tools. Its source list contained the authorized `fixture-catalog`
  and no `sie-bok` source; catalog detail and attributable usage resolved
  without SIE storage, and a SIE tool invocation failed closed with JSON-RPC
  `-32602`.
- The executable markers were
  `component_archives=textus-cbd-support sie_archives=0`,
  `mcp_tools=6 components=CbdSupport sie_components=0`,
  `information_sources=fixture-catalog sie_bok_sources=0`,
  `detail=textus-runtime:car@1.0.0 usage=RuntimeInspection.inspectRuntime`,
  `CBD_STANDALONE_INDEPENDENCE_OK`, and `CBD_STANDALONE_SAR_OK`.
- This evidence completes `P5-24` and Subphase 5.2. The next implementation
  boundary is Subphase 5.3 `P5-30`, deterministic bounded provider timeout,
  retry, backoff, and circuit-breaker policy.

Provider resilience foundation evidence recorded on 2026-07-15 JST:

- `ProviderResiliencePolicy` defines validated finite bounds for per-attempt
  timeout, retry count, exponential capped backoff, circuit failure threshold,
  and circuit open duration. Invalid and internally inconsistent values cannot
  become executable policy.
- `ProviderCircuitBreaker` implements closed, open, and single-probe half-open
  admission with caller-supplied `Instant` values. It has no ambient system or
  fixed production clock, so CNCF offset/manual execution time can remain the
  authority when the adapter wiring is added.
- `ProviderResilienceSpec` passed four executable scenarios covering inclusive
  policy boundaries, invalid policy rejection, threshold opening, deadline
  admission, concurrent half-open rejection, failed-probe reopening, and
  successful recovery.
- `docs/spec/provider-resilience-policy.md` records the canonical future
  property names, bounds, retry classification, circuit ownership, CNCF clock
  rule, and the remaining HTTP/ActionCall integration boundary.
- This checkpoint does not complete `P5-30`. Provider configuration loading,
  ActionCall execution-context propagation, classified HTTP retries/backoff,
  and Fuseki/Chroma circuit wiring remain the next bounded slice.

Provider resilience configuration evidence recorded on 2026-07-15 JST:

- `SemanticRuntimeConfig` now loads all six provider resilience properties and
  their equivalent environment variables, validates them as one policy, and
  rejects malformed, out-of-bound, or internally inconsistent explicit values
  instead of silently reverting to defaults.
- The validated policy is retained by `SemanticProviderDescriptor` and both
  `FusekiRdfDbConfig` and `ChromaVectorDbConfig`. The existing timeout remains
  active per HTTP attempt; retry/backoff/circuit execution is not presented as
  active before the execution-context wiring exists.
- Focused `ProviderResilienceSpec`, `SemanticIntegrationRuntimeSpec`, and
  `SemanticProviderSpec` execution passed 19 tests across three suites. The new
  configuration scenarios prove exact value transport and fail-closed malformed
  and excessive values.
- `P5-30` remains open. The next slice must establish a CNCF-owned deterministic
  delay mechanism, propagate ActionCall execution context/current time, classify
  transient HTTP outcomes, and execute Fuseki/Chroma retry and circuit policy.

Provider resilience execution-contract evidence recorded on 2026-07-15 JST:

- `ProviderResilienceExecutor` now owns one bounded attempt sequence, applies the
  configured per-attempt timeout, distinguishes transient from permanent
  outcomes, applies policy-derived capped backoff, and coordinates terminal
  availability outcomes with the provider-instance circuit breaker.
- `ProviderExecutionControl` supplies current time and delay behavior. The
  executor does not read an ambient clock or call `Thread.sleep`; controlled
  executable specifications advance virtual time when delay is requested.
- Permanent provider outcomes are returned without retry and do not increment
  availability failures. A failed CNCF delay stops the sequence and fails
  closed without starting another provider attempt.
- `ProviderResilienceExecutionSpec` proves deterministic attempt numbers,
  timeout propagation, 100/200 ms virtual backoff, permanent-outcome handling,
  open rejection without provider work, deadline probe recovery, and failed-
  delay behavior.
- Focused `ProviderResilienceSpec`, `ProviderResilienceExecutionSpec`, and
  `SemanticProviderSpec` execution passed 16 tests across three suites after a
  clean main/test recompilation.
- `P5-30` remains open. CNCF must expose the bounded delay through its internal
  component DSL after its concurrent execution-profile work settles; SIE must
  then propagate ActionCall execution context/current time and wire classified
  Fuseki/Chroma HTTP outcomes into this executor.

Provider HTTP classification evidence recorded on 2026-07-15 JST:

- `SemanticHttpResponse.requireSuccess` now maps the bounded transient status
  allowlist (`408`, `425`, `429`, `500`, `502`, `503`, `504`) to structured
  service-unavailable failures. Authentication, permission, not-found, request,
  redirect, and compatibility outcomes remain permanent.
- `ProviderFailureDisposition.classify` consumes semantic status from
  `Conclusion`; retry execution does not inspect message or response text.
  Provider response bodies are excluded from generated failure messages.
- `SemanticHttpResilienceSpec` proves the transient/permanent status matrix,
  response-body exclusion, one virtual-backoff retry for `503`, and immediate
  return for `400`.
- Focused `SemanticHttpResilienceSpec`, `ProviderResilienceExecutionSpec`, and
  `SemanticProviderSpec` execution passed 12 tests across three suites.
- The complete SIE suite passed 93 tests across 14 suites after the structured
  HTTP classification change.
- `P5-30` remains open. The remaining implementation boundary is CNCF internal
  delay binding plus ActionCall execution-context propagation into the actual
  Fuseki and Chroma adapter calls.

Provider HTTP execution-boundary evidence recorded on 2026-07-15 JST:

- `ProviderHttpExecutor` now combines one provider-owned circuit, classified
  retry, policy-derived backoff, per-attempt timeout, and `SemanticHttp`
  transport behind a single execution boundary.
- Every attempt receives the same caller-supplied CNCF `ExecutionContext`; the
  retry path does not construct a standalone context or read ambient time.
- `ProviderHttpExecutorSpec` proves context identity and timeout preservation
  across retry, permanent POST rejection without retry, open-circuit rejection
  without transport work, and virtual-deadline recovery.
- Focused `ProviderHttpExecutorSpec`, `SemanticHttpResilienceSpec`, and
  `ProviderResilienceExecutionSpec` execution passed nine tests across three
  suites.
- The complete SIE suite passed 96 tests across 15 suites after introducing the
  provider-owned HTTP execution boundary.
- `P5-30` remains open. Fuseki and Chroma must instantiate independent HTTP
  executors, SemanticIntegrationRuntime must transport ActionCall execution
  state, and CNCF must supply the internal delay implementation.

External provider adapter resilience evidence recorded on 2026-07-15 JST:

- The internal provider SPI now accepts a `ProviderInvocation` containing the
  caller-owned `ProviderExecutionControl` and CNCF `ExecutionContext` while
  preserving every existing public provider signature and the CML surface.
- Each `FusekiRdfDbProvider` and `ChromaVectorDbProvider` instance owns an
  independent `ProviderHttpExecutor`. Every execution-aware status, retrieval,
  mutation, indexing, and rebuild HTTP call uses that executor; the two
  providers share neither retry state nor circuit state.
- Chroma rebuild fallback job identifiers no longer read `Instant.now()`.
  Execution-aware calls delegate to CNCF execution-context ID generation, and
  source-compatible direct calls use a provider-local monotonic sequence.
- In-memory Vector rebuild identifiers follow the same rule: controlled
  CNCF ID generation on the invocation path and a provider-local sequence on
  the direct path. Repeated rebuilds remain collision-free on both paths.
- `ProviderAdapterResilienceSpec` proves that an open Fuseki circuit does not
  affect Chroma, an open call performs no HTTP work, a caller-clock deadline
  admits a successful Fuseki probe, and a Chroma transient response retries
  with the same execution context, bounded timeout, and 125 ms controlled
  delay.
- Focused `ProviderAdapterResilienceSpec`, `ProviderHttpExecutorSpec`, and
  `SemanticProviderSpec` execution passed 13 tests across three suites. The
  complete SIE suite passed 100 tests across 16 suites.
- `P5-30` remains open. `SemanticIntegrationRuntime` and ActionCall must select
  the execution-aware SPI path, and `ProviderExecutionControl.awaitDelay` must
  be implemented by the CNCF internal execution DSL before CAR operations can
  activate retry behavior.

Runtime provider-invocation propagation evidence recorded on 2026-07-15 JST:

- `SemanticIntegrationRuntime` now provides package-internal
  `ProviderInvocation` overloads for registration, indexing, semantic/RDF
  query, RDF publication, RDF/Vector replacement and removal, explanation,
  rebuild, and status while preserving every source-compatible public method.
- One common runtime dispatch boundary selects either the execution-aware SPI
  call or the compatibility call. A supplied invocation is retained across the
  Vector-first and RDF-enrichment parts of query and across the RDF-first and
  Vector-evidence parts of explanation.
- `SemanticIntegrationRuntimeInvocationSpec` drives actual Fuseki and Chroma
  adapters through query, both dataset replacement paths, rebuild, and status.
  All seven recorded HTTP attempts retain the same CNCF `ExecutionContext` and
  seven-second timeout; controlled rebuild ID generation and healthy status
  remain observable.
- Focused runtime/provider execution passed 12 tests across three suites. The
  complete SIE suite passed 101 tests across 17 suites.
- `P5-30` remains open. The final implementation boundary is ActionCall-owned
  `ProviderInvocation` construction, selection of the execution-aware runtime
  overloads, and CNCF internal DSL implementation of bounded delay.

Provider availability evidence recorded on 2026-07-15 JST:

- Each execution-aware Fuseki and Chroma call emits a provider-owned circuit
  observation with a monotonic revision. A closed circuit with a terminal
  failure is `degraded`, an open circuit is `unavailable`, the first successful
  call after impairment is retained as `recovered` until health observes it,
  and the next health observation is `ready`.
- Provider status diagnostics expose the transition, circuit state,
  consecutive failure count, and deterministic retry instant. They retain the
  existing provider identity and endpoint/dataset context without copying HTTP
  response bodies into diagnostics. Older concurrent completion observations
  cannot overwrite a newer provider state.
- `SemanticIntegrationRuntime.query` and `explain` return bounded partial
  results when either RDF or Vector retrieval succeeds. They fail with service
  unavailable only when every applicable provider fails. Aggregate status is
  `healthy` when both providers are operational, `degraded` when exactly one is
  operational, and `unavailable` when neither is operational.
- `ProviderAdapterResilienceSpec` proves
  `degraded -> unavailable -> recovered -> ready` using caller-controlled time,
  including an open-circuit observation that performs no HTTP work, recovery
  caused by retrieval before status, and rejection of a stale concurrent
  failure observation.
  `SemanticIntegrationRuntimeSpec` proves both RDF-only and Vector-only
  continuity in `AnyWordSpec` / `GivenWhenThen` form. Review-fix focused
  validation passed 25 tests across four suites.
- This evidence completes `P5-31`. The public source freshness/generation
  validator from `SMOKE-008` remains assigned to operational bounds under
  `P5-35`; it is not implied by provider health transitions.

Provider dataset lifecycle evidence recorded on 2026-07-16 JST:

- `ProviderDatasetLifecycle` is the common RDF/Vector mutation coordinator used
  by BoK term and component publishers. It rejects empty or mismatched dataset
  IDs before writing either provider and retains both provider outcomes after a
  partial failure.
- Aggregate mutation state is complete only when both provider results have no
  error and no failed, degraded, or unavailable status. Retry submits the same
  complete source generation to both providers; provider replacement semantics
  make the already successful side idempotent rather than append-only.
- `ProviderDatasetLifecycleCoordinationSpec` proves mismatched source identities
  create no RDF or Vector dataset and mismatched provider result identities are
  degraded. HTTP-shaped lifecycle specs prove Fuseki named-graph ownership and
  Chroma document-set replacement, source-scoped rebuild, and removal ownership.
- `BokComponentKnowledgeSpec` uses a fail-once Vector provider to prove degraded
  replacement, complete retry without duplicates, dataset rebuild, degraded
  removal, complete cleanup retry, and no post-cleanup rebuild resurrection.
  `BokTermRetrievalSpec` retains the prior typed generation until Vector
  replacement succeeds.
- Review-fix focused lifecycle validation passed 18 tests across four suites,
  and the complete repository validation passed 108 tests across 18 suites. The
  normative contract is recorded in
  `docs/spec/provider-dataset-lifecycle.md`. This evidence completes `P5-32`.

Provider connection security progress recorded on 2026-07-16 JST:

- `ProviderEndpointSecurityPolicy` admits HTTP only for configured literal
  loopback endpoints, requires HTTPS for non-loopback providers, and requires
  every production origin to match the exact origin set derived from the
  configured Fuseki and Chroma endpoints.
- Provider endpoints reject embedded user information, query data, and
  fragments. Provider status and structured HTTP failures expose canonical
  origins rather than configured paths or URI-carried sensitive values.
- `SemanticRuntimeConfig`, `SemanticProviderDescriptor`, and the Fuseki/Chroma
  factory boundary carry one typed endpoint policy. In-memory providers remain
  independent of external endpoint policy.
- SIE provider calls set CNCF `http.follow-redirects=false`; the CNCF driver
  therefore preserves a recognized redirect response without contacting an
  unvalidated redirect target.
- The normative contract and remaining credential boundary are recorded in
  `docs/spec/provider-connection-security.md`. `ProviderEndpointSecuritySpec`
  is the executable specification for this initial slice.
- Focused SIE validation passed 24 tests across four suites, complete SIE
  validation passed 115 tests across 19 suites, and complete CNCF validation
  passed 1,754 tests across 240 suites. The CNCF redirect specification also
  passed independently before the updated `0.5.1-SNAPSHOT` was published
  locally for downstream SIE validation.
- At this checkpoint, opaque credential resolution and authenticated header
  injection remained the next `P5-33` slice.

Provider authentication progress recorded on 2026-07-16 JST:

- `ProviderCredentialReference` accepts bounded
  `config-key/textus.sie.provider-secret.<provider>` references;
  `ProviderAuthentication` supports bearer, Basic, and API-key schemes without
  carrying raw credential values. The fixed namespace is always covered by CNCF
  sensitive-key redaction.
- `ProviderAuthenticationHeaders` authorizes the exact configured provider
  origin before delegating credential resolution to `ProviderExecutionControl`,
  then injects the header only into the execution-aware Fuseki or Chroma
  transport request. Every retry attempt re-resolves its credential.
- Authenticated direct compatibility calls fail before transport when no
  `ProviderInvocation` is available. Missing, invalid, and cross-origin failures
  omit both credential references and values.
- Focused provider authentication, endpoint security, adapter resilience, and
  runtime invocation validation passed 20 tests across four suites; complete
  repository validation passed 120 tests across 20 suites.
- At this checkpoint, `P5-33` remained open because operator configuration did
  not carry the non-secret provider authentication binding and ActionCall did
  not yet construct the execution-aware provider invocation. The next
  checkpoint records the ActionCall binding.

ActionCall provider-invocation progress recorded on 2026-07-16 JST:

- Public SemanticRetrieval register, index, query, explain, rebuild, and status
  ActionCalls construct one `ProviderInvocation` and select the
  execution-aware `SemanticIntegrationRuntime` overloads. The legacy private
  MCP facade routes its corresponding operations through the same invocation.
- The ActionCall adapter obtains the execution instant, execution context, and
  opaque credential value through CNCF internal DSL methods. It does not read
  an ambient clock, runtime resolved-parameter map, JVM properties, or process
  environment for those execution values.
- The adapter fails closed when retry delay is requested because CNCF does not
  yet expose bounded delay through the component internal DSL. This prevents a
  configured retry from silently skipping required backoff, but leaves
  `P5-30` open.
- `ComponentFactorySpec` proves the generated SemanticRetrieval rebuild
  ActionCall reaches the controlled execution path by observing a CNCF-derived
  Chroma fallback job identifier from an external provider response that omits
  `jobId`. Focused ActionCall/runtime validation passed 27 tests across two
  suites.
- `P5-33` also remains open. `SemanticRuntimeConfig` does not yet carry the
  non-secret provider authentication scheme and opaque credential reference,
  so authenticated operator configuration is not claimed through the public
  CAR surface.

Provider authentication configuration closure recorded on 2026-07-16 JST:

- `SemanticRuntimeConfig` accepts separate Fuseki and Chroma authentication
  scheme/reference pairs and carries the validated typed values through
  `SemanticProviderDescriptor` to standalone selected provider instances.
- CAR/SAR ActionCalls resolve the same metadata from CNCF resolved configuration
  through the internal config DSL. That per-call binding is authoritative and
  does not fall back to the standalone JVM/environment loader.
- Supported schemes are bearer, Basic, and API key. Each opaque reference must
  use `config-key/textus.sie.provider-secret.<provider>`; incomplete, empty,
  unsupported, or invalid metadata fails before CAR/SAR provider transport or
  during standalone runtime construction without reflecting submitted values.
- Credential values remain outside runtime configuration. The public
  SemanticRetrieval ActionCall test injects Chroma scheme, reference, and
  credential through CNCF resolved execution parameters, observes the value on
  the intended API-key request, and verifies the exact provider path and
  accepted response.
- Focused authentication configuration, public ActionCall, provider transport,
  runtime, and adapter validation passed 48 tests across four suites.
- Together with the previously verified HTTPS requirement, exact-origin
  authorization, non-following redirects, per-attempt credential resolution,
  retry rotation, and redacted failures, this evidence completes `P5-33`.

Provider CallTree observability progress recorded on 2026-07-16 JST:

- Each execution-aware Fuseki and Chroma HTTP call emits one `provider-http`
  span in the caller-owned CNCF CallTree. Each admitted transport attempt emits
  one nested `provider-http-attempt` span with attempt number, timeout, outcome,
  status, and transient/permanent disposition.
- The provider span correlates attempt/retry counts, circuit admission or
  rejection, circuit transition and revision, provider reachability, and final
  semantic outcome. Open-circuit rejection creates no attempt span, while a
  successful deadline probe records the half-open-to-closed transition.
- The observation model is allowlist-based. It excludes endpoint URLs, paths,
  query data, bodies, headers, credential references and values, and free-form
  provider errors before CNCF sanitization.
- `ProviderHttpExecutorSpec` proves retry and circuit correlation and verifies
  that representative URL query data, response content, and authorization
  values are absent from the rendered CallTree. Focused provider, runtime, and
  ActionCall validation passed 37 tests across four suites. The normative
  contract and remaining boundary are recorded in
  `docs/spec/provider-observability.md`.
- At this checkpoint, `P5-34` remained open. Structured logging/events, bounded
  metrics, retrieval-level correlation, and their executable sensitive-data
  controls were not yet implemented.

Semantic retrieval CallTree progress recorded on 2026-07-16 JST:

- Execution-aware semantic query, RDF query, and explanation now emit one
  `semantic-retrieval` span around their RDF and Vector provider calls. The
  span records fixed operation/provider labels, the effective requested limit,
  observed counts, and complete, partial, or unavailable outcomes.
- Provider outcomes distinguish success, failure, and intentional skip. A
  successful result from one provider after the other provider fails is
  correlated as partial while preserving the runtime continuity contract from
  `P5-31`.
- Search text, source identity, entity type and identity, provider response
  content, and provider error text are excluded from retrieval attributes.
  `SemanticIntegrationRuntimeInvocationSpec` proves complete, partial, and
  unavailable query, filtered query, RDF query, explanation, nested external
  provider spans, and sensitive-data exclusion.
- Focused retrieval, runtime, and provider validation passed 17 tests across
  three suites. `P5-34` remains open for structured events, bounded metrics,
  and executable controls over their export paths.

Observability framework dependency recorded on 2026-07-16 JST:

- CNCF `ObservabilityContext.emit*` accepts a structured `Record`, and the new
  `StructuredLogEvent` backend contract preserves those attributes for a
  structured backend while legacy backends retain their string-log behavior.
  `ObservabilityEngineSpec` proves the exact `Record` reaches a structured
  backend.
- CNCF still has no public generic component-metric registry for SIE-owned
  provider and retrieval metrics, and SIE does not yet emit the provider or
  retrieval structured events through this new contract.
- SIE does not introduce an independent logging or metrics stack because CNCF
  owns collection and export. `P5-34` remains open until the generic bounded
  metric surface and SIE event/metric bindings are complete; the existing
  provider/retrieval CallTree contract remains active meanwhile.

Semantic retrieval query-limit progress recorded on 2026-07-16 JST:

- `SemanticRetrievalPolicy` now resolves one non-negative effective limit for
  semantic query, RDF query, and explanation. Defaults are 10 results, the
  default maximum is 100, and an operator-configured maximum is itself bounded
  at 1000.
- Standalone runtime configuration binds
  `textus.sie.retrieval.default-limit` and
  `textus.sie.retrieval.maximum-limit`. CAR/SAR ActionCalls resolve the same
  keys from CNCF execution-context parameters through the internal config DSL;
  per-call values are authoritative, absent values use fixed component
  defaults, and malformed values fail before provider work without falling
  back to standalone configuration.
- Vector-first query enrichment and RDF-first explanation share one combined
  budget. Oversized requests are capped before either SPI is called, invalid
  policy relationships fail before provider work, and the existing negative
  request behavior remains a zero-result query.
- `SemanticRetrievalPolicySpec`, `SemanticIntegrationRuntimeSpec`,
  `SemanticIntegrationRuntimeInvocationSpec`, and `ComponentFactorySpec`
  passed 48 focused tests across four suites. The contract and remaining
  chunking/capacity/rebuild/embedding boundary are recorded in
  `docs/spec/semantic-retrieval-operational-bounds.md`; `P5-35` remains open.
- Release-checkpoint verification passed 133 tests across 21 suites with
  `sbt --batch test cozyBuildCAR` and rebuilt
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.

Semantic chunking parameter progress recorded on 2026-07-16 JST:

- `SemanticChunkingPolicy` now resolves one chunk-size/overlap pair before
  `indexDocument` or `rebuild` reaches the Vector DB SPI. The built-in defaults
  are 800/100, configured default maxima are 8192/2048, and absolute maxima are
  32768/8192 characters.
- Chunk size is at least 80, overlap is non-negative and within its configured
  maximum, and overlap must remain below chunk size. Invalid values are
  rejected rather than clamped, preventing one-character progress loops.
- Standalone runtime configuration owns four `textus.sie.chunking.*` keys.
  CAR/SAR ActionCalls resolve the same keys through CNCF execution parameters,
  use fixed component defaults when absent, and do not inherit standalone
  values. This controlled path covers SemanticRetrieval indexing/rebuild and
  KnowledgeStoreAdmin Chroma initialization/rebuild.
- Invalid index requests fail through `Consequence`. Because the existing
  rebuild ABI returns a job response, invalid rebuild parameters return
  `semantic-index-not-started`, `status=invalid`, and zero processed records
  without starting provider work. Invalid Chroma initialization also fails
  before source retrieval or provider registration.
- `SemanticChunkingPolicySpec`, `SemanticIntegrationRuntimeSpec`,
  `SemanticIntegrationRuntimeInvocationSpec`, and `ComponentFactorySpec`
  passed 54 focused tests across four suites. `P5-35` remains open for
  document/chunk-count capacity, provider capacity, rebuild execution control,
  and production embedding bounds.
- Release-checkpoint verification passed 142 tests across 22 suites with
  `sbt --batch test cozyBuildCAR`, rebuilt
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`, and completed
  normal CAR lint without failures. The 13 residual warnings remain the
  documented ambient-boundary, missing ABI baseline, and SNAPSHOT sbt-cozy
  findings.

Per-document indexing-capacity progress recorded on 2026-07-16 JST:

- `SemanticIndexingCapacityPolicy` now bounds each source/document at 1,048,576
  characters and 4,096 generated chunks by default. Configurable absolute
  maxima are 16,777,216 characters and 65,536 chunks.
- Standalone runtime configuration owns
  `textus.sie.indexing.maximum-document-characters` and
  `textus.sie.indexing.maximum-chunks-per-document`. CAR/SAR ActionCalls
  resolve the same keys from CNCF execution parameters and use fixed component
  defaults when absent.
- Source registration validates document size. Single-document indexing,
  registered-source indexing, and every document in Vector dataset replacement
  validate document size and generated chunk count before provider mutation.
- In-memory provider resolution cannot bypass the bound by omitting inline
  content. Chroma requests carry the effective limits, and SIE rejects a
  provider-reported chunk count above the requested maximum.
- `SemanticIndexingCapacityPolicySpec`, `SemanticIntegrationRuntimeSpec`,
  `SemanticProviderSpec`, `ComponentFactorySpec`,
  `ProviderDatasetLifecycleCoordinationSpec`, and `BokComponentKnowledgeSpec`
  passed 66 focused tests across six suites. `P5-35` remains open for aggregate
  provider capacity, rebuild execution control, and production embedding
  bounds.
- Release-checkpoint verification passed 148 tests across 23 suites with
  `sbt --batch test cozyBuildCAR`, rebuilt
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`, and completed
  normal CAR lint without failures. The same 13 documented ambient-boundary,
  missing ABI baseline, and SNAPSHOT sbt-cozy warnings remain.

Aggregate provider-capacity progress recorded on 2026-07-16 JST:

- `SemanticProviderCapacityPolicy` now bounds each source-owned dataset at
  10,000 documents and 100,000 chunks by default, and the complete Vector DB
  provider at 100,000 documents and 1,000,000 chunks by default. Configurable
  absolute maxima are 1,000,000/10,000,000 per dataset and
  10,000,000/100,000,000 per provider.
- Standalone runtime configuration owns four
  `textus.sie.indexing.maximum-*-per-dataset` and
  `textus.sie.indexing.maximum-provider-*` keys. CAR/SAR ActionCalls resolve
  the same keys from CNCF execution parameters and use fixed component
  defaults when absent.
- Index, complete Vector dataset replacement, and rebuild carry one resolved
  aggregate policy through the Vector DB SPI. Providers without the bounded
  mutation overloads fail closed. The in-memory provider validates projected
  dataset and complete-provider state before mutation, so rejection is atomic.
- Chroma requests carry all four maxima. Optional provider document/chunk
  counts in responses are validated; response validation detects but cannot
  undo a remote provider that ignored its pre-mutation contract.
- `SemanticProviderCapacityPolicySpec`, `SemanticIntegrationRuntimeSpec`,
  `SemanticProviderSpec`, `ComponentFactorySpec`,
  `BokComponentKnowledgeSpec`, `ProviderDatasetLifecycleCoordinationSpec`, and
  `ProviderDatasetLifecycleSpec` passed 70 focused tests across seven suites.
  `P5-35` remains open only for rebuild execution control and production
  embedding bounds.
- Release-checkpoint verification passed 153 tests across 24 suites with
  `sbt --batch test cozyBuildCAR`, rebuilt
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`, and completed
  normal CAR lint without failures. The same 13 documented ambient-boundary,
  missing ABI baseline, and SNAPSHOT sbt-cozy warnings remain.

Rebuild batch/admission progress recorded on 2026-07-16 JST:

- `SemanticRebuildExecutionPolicy` bounds rebuild traversal at 500 records per
  batch by default with an absolute maximum of 10,000, and bounds concurrent
  submissions at one by default with an absolute maximum of 16.
- Standalone runtime configuration owns `textus.sie.rebuild.batch-size` and
  `textus.sie.rebuild.maximum-concurrent-jobs`. CAR/SAR ActionCalls resolve the
  same keys from CNCF execution parameters and use fixed component defaults
  when absent.
- Runtime rebuild carries the policy through the Vector DB SPI. Providers
  without the complete bounded overload fail closed. In-memory rebuild batches
  source and dataset-document traversal, rejects excess concurrent submissions
  as `busy`, and releases admission after every terminal local outcome.
- Chroma applies the same local submit gate and sends both values to the remote
  endpoint. The remote endpoint owns active asynchronous job enforcement after
  an accepted response; SIE does not yet expose job observation or cancellation
  operations in CML.
- `SemanticRebuildExecutionPolicySpec`, `SemanticProviderCapacityPolicySpec`,
  `SemanticIntegrationRuntimeSpec`, `SemanticProviderSpec`,
  `ComponentFactorySpec`, `BokComponentKnowledgeSpec`,
  `ProviderDatasetLifecycleCoordinationSpec`, and
  `ProviderDatasetLifecycleSpec` passed 73 focused tests across eight suites.
  `sbt --batch Test/compile` also passed. `P5-35` remains open for asynchronous
  rebuild observation/cancellation/recovery and production embedding bounds.
- Release-checkpoint verification passed 156 tests across 25 suites with
  `sbt --batch test cozyBuildCAR`, rebuilt
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`, and completed
  normal CAR lint without failures. The same 13 documented ambient-boundary,
  missing ABI baseline, and SNAPSHOT sbt-cozy warnings remain.

Rebuild job lifecycle progress recorded on 2026-07-16 JST:

- CML now generates provider-neutral `getRebuildStatus`, `cancelRebuild`, and
  `retryRebuild` operations with category-correct query/command request values
  and the existing `JobResultResponse`. The operations remain outside the
  MCP-ready allowlist.
- Runtime and Vector DB SPI expose observation, cooperative cancellation, and
  retry recovery. Unknown providers return `unsupported`; unknown jobs remain
  explicit `not-found` states rather than synthetic job records.
- The in-memory provider records request/result state for its process lifetime,
  checks cancellation between batches, preserves the previous index on
  cancellation, and retries terminal jobs as distinct attempts using the
  original bounded policies. It does not claim restart-durable job history.
- Chroma maps lifecycle calls to collection-scoped `POST rebuild/status`,
  `POST rebuild/cancel`, and `POST rebuild/retry` endpoints through the existing
  CNCF-controlled provider invocation and resilience path. Unknown jobs are
  provider result states; transport failures remain `unavailable`.
- `sbt --batch cozyGenerate` generated 60 Scala sources and
  `sbt --batch Test/compile` passed. `SemanticRebuildJobLifecycleSpec`,
  `SemanticRebuildExecutionPolicySpec`, `SemanticProviderSpec`,
  `SemanticIntegrationRuntimeSpec`, and `ComponentFactorySpec` passed 63
  focused tests across five suites. `P5-35` remains open only for production
  embedding bounds.

Production embedding bounds progress recorded on 2026-07-16 JST:

- `SemanticEmbeddingPolicy` defines the supported
  `textus.sie.embedding.v1` adapter protocol, bounded model identity, default
  128 dimensions, 128-item request batches, and a 30-second embedding timeout.
  Absolute maxima are 65,536 dimensions, 2,048 items, and 300 seconds.
- Standalone properties and CNCF ActionCall resolved parameters bind the same
  five `textus.sie.embedding.*` keys. Invalid configuration fails before
  provider work and ActionCalls do not inherit standalone values.
- Chroma indexing, dataset replacement, query, and rebuild requests carry the
  complete embedding contract. Compatible responses must echo the accepted
  identity and execution values; missing or mismatched echoes fail closed.
- The KS-14 adapter validates exact protocol/model/dimensions, applies the
  requested batch size, and admits timeout only within its configured maximum.
  The deterministic adapter has no downstream model call; production adapters
  must apply the same timeout to their model client.
- Review hardening binds each Chroma collection to persistent protocol/model/
  dimension metadata, rejects heartbeat capabilities below the configured
  batch or timeout, and carries chunking, document, dataset, provider, and
  rebuild bounds into the KS-14 adapter. Adapter validation and embedding are
  completed before destructive replacement begins.
- Scala test compilation and seven pure Python embedding/dataset contract tests
  passed. Full Scala, CAR build, and lint evidence is recorded by the release
  checkpoint below. This closes `P5-35` without moving embedding model execution
  into the CAR.

Production embedding hardening release checkpoint recorded on 2026-07-16 JST:

- `sbt --batch test cozyBuildCAR` passed all 163 Scala tests and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.
- `python3 -m unittest discover -s docker/ks-14/sie-embedding -p 'test_*.py'`
  passed all seven Python contract tests.
- `docker compose -f docker/ks-14/docker-compose.yml config --quiet` passed,
  and `docker compose -f docker/ks-14/docker-compose.yml build sie-embedding`
  built the reference adapter image with the persistent embedding contract
  module included.
- Normal `cncf-car-lint` completed without `FAIL`. It retained warnings for the
  missing released ABI baseline, development SNAPSHOT dependencies, and
  pre-existing ambient clock/filesystem/config boundaries outside this slice.
- Knowledge-frame materialization and administration job timestamps touched by
  this slice now use the caller-owned CNCF `ExecutionContext.clock`; no ambient
  clock call remains in a changed Scala file.

Standalone operation disposition recorded on 2026-07-16 JST:

- `docs/spec/standalone-operation-disposition.md` inventories the former
  semantic, runtime, administration, REST, CLI, and MCP surfaces from standalone
  commit `9ee84356d88c7f77d24fb386607de13967efda73`.
- Every former surface is assigned exactly one `CAR`, `ADMIN`, `PLATFORM`, or
  `REMOVED` disposition. Legacy JSON and transport aliases are explicitly not
  compatibility targets.
- `StandaloneOperationDispositionSpec` proves all retained generated operation
  targets exist, removed `explainConcept` and `getNeighbors` aliases stay absent,
  and administration operations remain outside MCP-ready publication. Focused
  validation passed its one executable scenario.
- This closes `P5-40`. The next independently executable migration item is
  `P5-41`, stable Fuseki graph and Chroma collection movement/rebuild evidence.

Standalone operation disposition release checkpoint recorded on 2026-07-16 JST:

- `sbt --batch test` passed all 164 Scala tests, including service-qualified
  migration-target and MCP-publication assertions.
- Normal `cncf-car-lint` completed without `FAIL`; its pre-existing ambient
  boundary, ABI baseline, and development SNAPSHOT warnings remain tracked for
  later Phase 5 work.
- `git diff --check` passed before staging.

Provider dataset migration progress recorded on 2026-07-16 JST:

- Standalone evidence confirms Fuseki `/ds` used an unowned default graph and
  legacy Chroma `simplemodeling` records lacked both dataset ownership and a
  persistent embedding identity. In-place adoption is prohibited.
- `docs/spec/provider-dataset-migration.md` defines canonical-source rebuild,
  stable cross-provider dataset identity, staged Chroma collection isolation,
  exact provider inventory verification, switch, and rollback retention
  boundaries.
- `ProviderDatasetMigration.rebuildAndVerify` coordinates replacement and
  verifies expected RDF concept and Vector document identities through
  `inspectDataset` SPI operations. It distinguishes verified,
  publication-degraded, and verification-failed outcomes without depending on
  semantic-search ranking or result limits.
- `ProviderDatasetMigrationSpec` covers validation-before-mutation, idempotent
  in-memory rebuild, missing inventory evidence, and HTTP-shaped Fuseki named
  graph plus staged Chroma collection inspection behavior for
  `urn:textus:sie:html-site`.
- `sbt --batch test` passed all 168 Scala tests. `python3 -m unittest discover
  -s docker/ks-14/sie-embedding -p 'test_*.py'` passed all 8 KS-14 adapter
  tests, including exact dataset inventory behavior.
- Normal `cncf-car-lint` completed without `FAIL`. Its pre-existing ambient
  boundary, ABI baseline, and development SNAPSHOT warnings remain tracked for
  later Phase 5 work.
- This closes `P5-41` at the provider migration contract boundary. `P5-42`
  remains responsible for concrete RDF/Vector/HtmlIndexer administration
  procedures and metadata-only defaults.

Provider administration procedure progress recorded on 2026-07-16 JST:

- `KnowledgeStoreAdmin.initializeFuseki` now separates the physical Fuseki
  dataset from a stable logical `datasetId`, replaces only that source-owned
  named graph, fails declared source fetch/load errors, and verifies its triple
  count before success.
- `KnowledgeStoreAdmin.initializeChroma` now replaces a source-owned
  `VectorDataset` instead of relying on an unscoped document upsert. It retains
  source registration for rebuild and requires exact inventory read-back.
- `KnowledgeStoreAdmin.indexHtmlSite` uses the same Vector replacement and
  inventory boundary. Job identity and component HTTP work use the CNCF
  execution context; normal BoK ingestion remains metadata-only and never calls
  HtmlIndexer.
- `docs/spec/provider-administration-procedures.md` defines physical/logical
  identity, operation sequence, failure behavior, MCP exclusion, and the P5-43
  deployment-procedure boundary.
- Focused `ComponentFactorySpec` and `HtmlSiteIndexerSpec` validation passed all
  41 tests after CML regenerated 61 Scala sources.
- This closes `P5-42`. `P5-43` is the next standalone migration item and owns
  configuration, credentials, startup, staged rollout, coexistence, rollback,
  cleanup, and a live operator dry run.

Provider operator migration evidence recorded on 2026-07-16 JST:

- `docs/spec/provider-operator-migration.md` records configuration and opaque
  credential boundaries, startup/readiness, staged rollout, coexistence,
  rollback, and source-owned cleanup.
- `scripts/phase5/run-provider-migration-dry-run.sh` starts local KS-14 stores
  and an owned SIE process, then drives the public `KnowledgeStoreAdmin`
  initialization routes using only `urn:textus:sie:dry-run:*` and the separate
  `simplemodeling-v2-dry-run` collection.
- The live lifecycle printed `SIE_PROVIDER_MIGRATION_DRY_RUN_OK` and
  `SIE_PROVIDER_MIGRATION_LIFECYCLE_OK`. It verified exact Fuseki/Chroma
  inventories and removed only its owned graph and dataset.
- Legacy collection coexistence required the KS-14 adapter heartbeat to report
  service liveness only; selected collections retain embedding identity
  validation at each data operation.
- Fuseki's valid `201 Created` data response exposed a missing protocol status
  in `simplemodeling-lib`. `goldenport-core` tests passed 371/371 after adding
  `Created`; CNCF `HttpDriverSpec` passed 6/6 after its regression case, and
  tested `0.4.1-SNAPSHOT` / `0.5.1-SNAPSHOT` artifacts were published locally.
- This closes `P5-43`.

Provider resilience ActionCall delay closure recorded on 2026-07-16 JST:

- CNCF exposes the bounded `await_delay` internal DSL. It rejects negative
  duration, records the capability invocation, advances the active manual
  execution profile by the requested duration, and uses the CNCF realtime
  scheduler otherwise. `ExecutionClockDslSpec` passed 3/3 focused scenarios,
  including execution-context-owned manual-clock advancement without a global
  static binding.
- SIE `ProviderActionCallSupport.awaitDelay` delegates directly to that DSL;
  no SIE provider retry path calls `Thread.sleep` or reads an ambient clock.
- Existing virtual-time provider resilience specifications retain deterministic
  retry, backoff, circuit, and independent Fuseki/Chroma adapter coverage.
  `ComponentFactorySpec` now adds CAR boundary evidence: an
  `initializeChroma` ActionCall receives one `503` source-registration result,
  retries through the caller-owned ActionCall context, completes successfully,
  and issues exactly two registration requests.
- `sbt --batch 'testOnly
  org.simplemodeling.textus.semanticintegration.ProviderResilienceExecutionSpec
  org.simplemodeling.textus.semanticintegration.ProviderHttpExecutorSpec
  org.simplemodeling.textus.semanticintegration.ComponentFactorySpec'` passed
  47/47 scenarios. Together with the focused CNCF DSL specification, this
  completes `P5-30`.

Bounded component-metric foundation recorded on 2026-07-16 JST:

- CNCF now exposes `ComponentMetricsRegistry` for component-owned metrics. A
  metric declaration fixes its name, permitted label keys, and a maximum of at
  most 256 series; labels are normalized to bounded machine values and an
  unapproved label or new over-limit series is rejected without recording it.
- The built-in `metrics` component, runtime dashboard, and OpenTelemetry metric
  export receive the new `component` scope. The registry aggregates count,
  error count, and optional duration values while retaining the existing
  entity-access and runtime-metric contracts.
- CNCF focused validation passed 29/29 tests across `ComponentMetricsRegistrySpec`,
  `MetricsComponentSpec`, and `ObservabilityEngineSpec`.
- This establishes the remaining shared infrastructure for `P5-34`; it does
  not close the item. SIE must next emit safe provider and retrieval structured
  events and metrics for attempts, retries, latency, circuit rejection,
  provider availability, and partial retrieval outcomes.

Provider observability completion recorded on 2026-07-16 JST:

- `SemanticObservability` is the only SIE binding from provider/retrieval
  execution to CNCF structured events and `ComponentMetricsRegistry`. It uses
  caller-owned `ExecutionContext.observability` and `ExecutionContext.clock`;
  it does not construct a second context or use a system clock.
- `semantic.provider.completed` and `semantic.retrieval.completed` emit only
  allowlisted operational fields. Fixed, bounded metrics cover provider
  attempts, retries, latency, circuit rejection, availability, and complete,
  partial, or unavailable retrieval outcomes. Every declaration fixes the
  `component=textus-semantic-integration-engine` identity label and a 128-series
  limit.
- `ProviderHttpExecutorSpec` passed 3/3 scenarios, including retry, circuit
  rejection, metrics, structured event output, and URL/header/body exclusion.
  `SemanticIntegrationRuntimeInvocationSpec` passed 4/4 scenarios, including
  partial and unavailable retrieval, metrics/event output, and query/source/
  provider-response exclusion.
- `sbt --batch cozyBuildCAR` built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car` after the
  observability binding.
- The normative event, metric, clock, and sensitive-data contract is recorded
  in `docs/spec/provider-observability.md`. This completes `P5-34`.

Standalone query-response disposition completion recorded on 2026-07-16 JST:

- `SemanticRetrieval.query` and `SemanticRetrieval.explain` explicitly return
  generated `SemanticQueryResponse`; the optional CNCF KnowledgeFrame is the
  current reusable knowledge artifact.
- Standalone `QueryResult`, `RagResult`, `Concept`, `Passage`, graph JSON, and
  their REST, CLI, and MCP response routes have no adapter, field alias, or
  shape-preserving compatibility contract. Current generated CML/OpenAPI/Help
  output is authoritative.
- `StandaloneOperationDispositionSpec` verifies both generated output types and
  the absence of legacy operation/response names. The authoritative migration
  text is `docs/spec/standalone-operation-disposition.md`. This completes
  `P5-44`.

Dependency and runtime compatibility audit recorded on 2026-07-16 JST:

- `project.yaml` declares the current SIE `0.2.0-SNAPSHOT` development
  coordinate, Scala `3.3.8`, Cozy `0.3.0-SNAPSHOT`, exact CNCF
  `0.5.1-SNAPSHOT` compile/test dependency, and independent CNCF runtime
  minimum/tested declarations. It declares `jsoup:1.18.1` as the only
  component-local runtime library and no component ABI dependency.
- The resolved development classpath also contains CNCF-owned
  `goldenport-core:0.4.1-SNAPSHOT` and
  `simplemodeling-model:0.2.0-SNAPSHOT`. The current artifact is therefore
  intentionally not ready for final publication; released CNCF and toolchain
  choices, remote-repository resolution, and a released SIE coordinate remain
  explicit prerequisites.
- `docs/spec/dependency-runtime-compatibility-audit.md` defines the ownership
  boundaries and release preconditions. `ProjectRuntimeCompatibilitySpec`
  verifies the current declaration separation. This completes `P5-50` without
  publishing any artifact.

Strict-lint time boundary progress recorded on 2026-07-16 JST:

- BoK term and component projection now receive an explicit observation time;
  direct non-ActionCall projection is deterministic at `Instant.EPOCH`.
- `KnowledgeStoreAdmin.ingestBokKnowledgeSource` obtains that time exclusively
  from `ActionCall.Core.executionContext.clock`. The fixed-clock ActionCall
  executable specification observes the same instant in the returned
  KnowledgeFrame.
- This removes the three BoK ambient-clock strict-lint warnings. P5-51 remains
  open for configuration/filesystem boundary work, released ABI baseline, and
  toolchain publication readiness.

Strict-lint configuration boundary progress recorded on 2026-07-16 JST:

- `SemanticRuntimeConfig.load()` now has deterministic defaults and never reads
  process environment or system properties. Explicit standalone configuration
  is passed as a map; component execution retains CNCF ActionCall configuration
  as its only dynamic input.
- No-argument SIE runtime and component factories use the same explicit default
  configuration. Provider resilience specifications no longer mutate
  process-wide system properties.
- This removes the ambient-environment strict-lint warning. P5-51 remains open
  for BoK filesystem boundaries, released ABI baseline, and toolchain
  publication readiness.

Resource DSL migration and P5-51 evidence recorded on 2026-07-17 JST:

- CNCF now provides the read-only `ExecutionContext.resources` internal DSL.
  `BokKnowledgeSourceReader` and `BokComponentMetadataReader` accept the
  caller-owned execution context, parse an absolute resource reference, derive
  only safe child references, and read text only through that DSL. The BoK
  readers no longer call host filesystem or direct HTTP APIs.
- SIE resolves the local `goldenport-cncf:0.5.1-SNAPSHOT` development artifact
  containing the Resource Reference DSL. `BokKnowledgeSourceSpec`,
  `BokComponentMetadataSpec`, `HtmlSiteIndexerSpec`, and
  `ComponentFactorySpec` passed 51 tests with the same logical reference
  contract used by configured and in-memory resource providers.
- Strict CAR lint reported no internal-DSL or direct filesystem warning. Its
  only warnings are the documented first-release `abi.baseline.missing` note
  and the explicit development-toolchain `sbt-cozy 0.1.15-SNAPSHOT` note.
  The generated ABI manifest and CAR descriptor both passed. This completes
  `P5-51`; creating a released ABI baseline and replacing development
  SNAPSHOT toolchain dependencies remain publication prerequisites, not a
  reason to fabricate a first-release baseline.

Documentation agreement evidence recorded on 2026-07-17 JST:

- `README.md` and `docker/ks-14/README.md` identify the same three lifecycle
  modes, seven public read-only MCP operations, provider-administration
  exclusion, and CBD Support ownership of component detail and usage guidance.
- The packaged-CAR lifecycle printed `SIE_PACKAGED_CAR_ROUTES_OK`,
  `SIE_BOK_FIXTURE_PROBE_OK`, and `SIE_PACKAGED_CAR_MCP_OK` after loading the
  current archive from the local warehouse. It exercised canonical Help,
  Manual, OpenAPI, JSON-RPC MCP discovery, and the generated descriptor route
  from the packaged runtime.
- Packaged Docker execution uses mounted CNCF configuration and a dedicated
  loopback sidecar Compose topology. The reference manual, KS-14 guide,
  provider connection-security contract, and knowledge-structure driver now
  state that boundary consistently; Docker service names are not admitted as
  plaintext provider origins.
- `cncf_car_lint.py --strict` reported no failure. The only warnings remain the
  explicitly allowed first-release ABI baseline absence and the intentional
  `sbt-cozy 0.1.15-SNAPSHOT` development-toolchain note.
- This completes `P5-53`. The current-artifact SAR composition rerun is still
  required for `P5-52`; it is not implied by this documentation check.

CAR publish-readiness assessment recorded on 2026-07-17 JST:

- `sbt --batch test` passed 172 tests in 30 suites. `git diff --check` passed.
  Strict CAR lint has no failure, with only the already accepted first-release
  ABI baseline and development `sbt-cozy 0.1.15-SNAPSHOT` warnings.
- The current `0.2.0-SNAPSHOT` CAR is usable for intentional local development
  publication: the Phase 5 packaged-CAR lifecycle has published and consumed
  the exact archive from the configured local warehouse.
- It is not ready for public release. `project.yaml` selects Cozy
  `0.3.0-SNAPSHOT` and CNCF `0.5.1-SNAPSHOT`; the resolved classpath also uses
  `goldenport-core 0.4.1-SNAPSHOT` and
  `simplemodeling-model 0.2.0-SNAPSHOT`. `project/plugins.sbt` selects
  `sbt-cozy 0.1.15-SNAPSHOT`, and no released SIE ABI baseline exists yet.
- Public-release order is: publish the prerequisite CNCF/toolchain libraries
  through their respective readiness workflows, update this CAR to their
  released coordinates, choose a non-SNAPSHOT SIE version, retain that version's
  ABI manifest as the baseline, rerun CAR publish-readiness, then invoke
  `cncf-car-publish` for this CAR. Recursive publication requires the explicit
  `cncf-car-publish-recursive` workflow after prerequisite readiness passes.
- `P5-54` remains open because this assessment is intentionally not a passing
  public-release readiness result and does not publish any artifact.

CAR publish-readiness rerun recorded on 2026-07-20 JST:

- `sbt --batch test` passed 172 tests in 30 suites. `git diff --check` passed
  from a clean SIE worktree. The current generated inputs remain
  `target/cozy/abi-manifest.json` and
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.
- `cncf_car_lint.py --strict` reported no failure. It retained two release
  blockers: no released SIE ABI baseline is available for compatibility
  comparison, and `project/plugins.sbt` still selects the development
  `sbt-cozy 0.1.15-SNAPSHOT`.
- Public-release dependency declarations remain development-only: SIE is
  `0.2.0-SNAPSHOT`, `goldenport-cncf` is `0.5.1-SNAPSHOT`, the CAR dependency
  `textus-scraper` is `0.1.1-SNAPSHOT`, and the generator toolchain is Cozy
  `0.3.0-SNAPSHOT` plus sbt-cozy `0.1.15-SNAPSHOT`. CNCF in turn declares
  `goldenport-core 0.4.1-SNAPSHOT` and
  `simplemodeling-model 0.2.0-SNAPSHOT`.
- Therefore this CAR is not publish-ready for public release. The required
  release order is: publish the CNCF prerequisite libraries, publish CNCF,
  publish released Cozy and sbt-cozy artifacts, publish the compatible
  `textus-scraper` CAR, update SIE to those released coordinates and a new
  non-SNAPSHOT version, retain that release ABI manifest as the baseline, then
  rerun CAR publish-readiness. No publish action occurred in this assessment.
- `P5-54` remains unchecked. The earlier P5-53 evidence sentence that said a
  current-artifact SAR rerun was still required is superseded by the checked
  `P5-52` ledger evidence; it is not an additional release-readiness task.

Phase closure decision recorded on 2026-07-21 JST:

- The owner explicitly defers public CAR publication. Phase 5 therefore closes
  on verified integration, hardening, migration, and readiness assessment; it
  does not claim that the current development CAR is publicly publishable.
- `P5-54` is complete as a documented public-readiness assessment and defer
  decision. The retained release prerequisites are published compatible CNCF,
  Cozy, sbt-cozy, and `textus-scraper` artifacts; a non-SNAPSHOT SIE version;
  and a retained first-release ABI baseline. A future release track must update
  the declared coordinates and rerun CAR publish-readiness before invoking a
  CAR publish workflow.
- `P5-55` is complete. The recorded evidence includes the 2026-07-20 full
  test result (172 tests in 30 suites), generated ABI and CAR artifact paths,
  strict-lint warning state, current runtime/provider evidence, and the
  explicit decision that publication ownership is outside this phase.
- No public artifact publication, dependency publication, version normalization,
  or release-baseline fabrication occurred during Phase 5.
