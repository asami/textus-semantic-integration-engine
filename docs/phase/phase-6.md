# Phase 6: Knowledge Federation Boundary and BoK Extraction

Stage Status:
- Current status: DONE
- Owner: Textus SIE and Textus BoK maintainers
- Current step: Phase closed. Public CAR publication and released ABI
  baselines remain deferred to the later release track.
- Completed boundary: Supported consumers use `textus-bok`, the SIE
  BoK-specific surface is removed, and the representative SAR policy and
  ownership workflows pass on the standard port `18005`.
- Update rule: Update this block when the active subphase changes, an item in
  `phase-6-checklist.md` changes, or verification evidence is recorded.
- Closure basis: This phase is DONE only when every item in
  `phase-6-checklist.md` is checked and final cross-repository validation and
  review evidence is recorded here.

## Purpose

Make SIE a knowledge-domain-neutral federation engine and create
`textus-bok` as the component that owns BoK terminology and CAR/SAR existence
knowledge.

The stable ownership and migration decisions are defined in
[`knowledge-federation-bok-boundary.md`](../design/knowledge-federation-bok-boundary.md).
The provider-neutral behavior required between domain components and SIE is
defined in
[`federation-component-contract.md`](../spec/federation-component-contract.md).
This document records only Phase 6 execution state and evidence.

## Repository Scope

- `textus-semantic-integration-engine`: generic contract, runtime, SIE MCP
  migration, and phase ledger.
- `/Users/asami/src/dev2026/textus-bok`: new Cozy CAR, BoK behavior, MCP,
  fixtures, and documentation.
- `textus-cbd-support`: integration evidence only unless the three-component
  handoff requires a change.
- representative SAR, Codex setup, and `cncf-bok-*` skills: consumer migration
  after the BoK MCP surface is executable.

Public publication and Phase 5 release prerequisites remain deferred to the
later release track.

## Work State

### Subphase 6.1: Boundary and Contract Freeze

Checklist: `P6-01` through `P6-06`.

The ownership inventory, dependency direction, provider-neutral contract, and
HtmlIndexer disposition are recorded. This subphase is complete when every
item in that range is checked.

### Subphase 6.2: Generic SIE Surface

Checklist: `P6-10` through `P6-15`.

Implement and verify the generic CML/ABI, runtime path, non-BoK fixture,
provider-backed behavior, and final generic MCP allowlist.

The generic runtime work through `P6-14` precedes BoK extraction. `P6-15` is a
final-state gate and is intentionally verified after the consumer migration and
SIE removal work in `P6-34` and `P6-35`; disabling the transitional BoK tools
before then would contradict the migration order.

### Subphase 6.3: textus-bok CAR Baseline

Checklist: `P6-20` through `P6-25`.

Scaffold the new CAR with Cozy, implement BoK-owned models and behavior against
the SIE component contract, and migrate executable specifications and
documentation.

### Subphase 6.4: BoK MCP Migration

Checklist: `P6-30` through `P6-35`.

Expose the four BoK tools from `textus-bok`, prove parity, migrate consumers,
and then remove the old BoK surface from SIE.

### Subphase 6.5: SAR, Skills, and CBD Handoff

Checklist: `P6-40` through `P6-44`.

Verify the three-component SAR and move `cncf-bok-terms` and
`cncf-bok-components` to the BoK-owned MCP endpoint.

### Subphase 6.6: Closure

Checklist: `P6-50` through `P6-55`.

Run complete cross-repository specifications, CAR builds, lint, runtime modes,
SAR workflow, documentation reconciliation, final review, and commit audit.

## Validation Required for Closure

- focused and complete executable specifications in every changed repository;
- `sbt --batch test cozyBuildCAR` and normal CAR lint for both CARs;
- generic in-memory and required provider-backed SIE workflows;
- metadata-only BoK ingestion and all BoK MCP result classes;
- representative SAR composition with SIE, `textus-bok`, and CBD Support;
- skill and Codex consumer checks;
- `git diff --check` and final `cncf-review` without actionable findings.

## Evidence

Phase entry recorded on 2026-07-21 JST:

- Phase 5 is closed at commit `b55ed0f`; public CAR publication is deferred.
- SIE was clean at Phase 6 entry.
- Inventory confirmed generic retrieval/provider behavior and BoK-specific CML,
  runtime, MCP, fixture, script, and documentation behavior in SIE.
- `/Users/asami/src/dev2026/textus-bok` did not exist at entry.
- No explicit human-confirmation gate is defined for Phase 6.

Boundary correction recorded on 2026-07-21 JST:

- Stable ownership, dependency, MCP, HtmlIndexer, and migration decisions moved
  from this phase ledger to the design document after `cncf-review` identified
  a document-lifecycle violation.
- Provider-neutral source identity, replacement, document/assertion, evidence,
  provenance, inspection, removal, retrieval, status, failure, provider
  isolation, and executable-evidence behavior moved to the specification.
- Existing `KnowledgeStoreAdmin.indexHtmlSite`, `HtmlSiteIndexer`,
  `HtmlSiteIndexerSpec`, and provider administration specifications confirm the
  optional HTML path is source-agnostic, explicit, non-MCP, and independent of
  default metadata-only BoK ingestion.

Generic component baseline recorded on 2026-07-21 JST:

- Canonical CML now defines non-MCP `KnowledgeFederation.replaceDataset`,
  `removeDataset`, and `inspectDataset` operations with typed document,
  assertion, evidence, request, and response models. Generated ABI inspection
  confirms all three operations and contains no provider SPI type.
- Handwritten ActionCalls validate the generic records, resolve providers and
  policy through the CNCF execution context, and coordinate source-owned RDF
  and Vector replacement/removal/inspection through the established lifecycle.
- In-memory retrieval preserves the domain source ID and embeds attributable
  evidence URI, version, observed-time, and freshness fields in structured
  provider metadata.
- `testOnly ComponentFactorySpec ProviderDatasetLifecycleCoordinationSpec`
  passed 43 tests in two suites. It covers the generated service, complete
  replacement, inspection, source-scoped non-BoK retrieval, evidence transport,
  removal, non-MCP policy, and existing provider coordination checks.
- `cozyBuildCAR` produced
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.
- The declared Cozy `0.3.0-SNAPSHOT` artifact route currently fails before CML
  parsing with a `simplemodeling-model OperationField` binary-linkage error.
  Validation used the supported launcher override
  `COZY_RUNTIME_DEV_DIR=/Users/asami/src/dev2025/cozy`, whose current source
  runtime generated 64 Scala sources successfully. Normal artifact-route repair
  remains required before Phase 6 closure.

Federation baseline review fixes recorded on 2026-07-21 JST:

- Dataset source ownership, generation, logical content digest, expected record
  identities, and counts are stored as one provider-neutral manifest in both
  provider projections. A fresh federation runtime wrapper reconstructs state
  from provider inventory rather than process-local memory.
- Inspection compares RDF and Vector inventory identities and manifests with the
  expected generation. Missing or externally changed projections are reported
  as `degraded` or `unavailable`, not stale `complete` state.
- The Chroma adapter and KS-14 embedding service preserve document `sourceId`
  and dataset manifest metadata through replacement and inspection. Fuseki
  persists the same manifest in the source-owned named graph.
- Federation CML value attributes use nominal semantic datatypes; normal CAR
  lint no longer reports raw-string value warnings.
- `testOnly KnowledgeFederationRuntimeSpec ComponentFactorySpec
  ProviderDatasetLifecycleSpec ProviderDatasetLifecycleCoordinationSpec` passed
  48 tests in four suites. The KS-14 dataset lifecycle Python suite passed four
  tests.
- Complete `sbt --batch test cozyBuildCAR` validation passed 183 tests in 33
  suites, reused 72 generated Scala sources, and rebuilt
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.
- Review confirmed that private class names remain UpperCamelCase under the
  class-name rule; underscore naming applies to private methods and values, whose
  touched-file scan passed.

Generic executable semantics recorded on 2026-07-21 JST:

- `KnowledgeFederationRuntimeSpec` now proves process-wrapper recovery,
  validation-before-mutation for a reused generation, provider inventory-loss
  degradation, fail-once Vector replacement followed by idempotent convergence,
  and removal without rebuild resurrection.
- Its non-BoK architecture fixture publishes generic documents, assertions, and
  evidence, then passes source-scoped query, entity explanation, rebuild, and
  healthy status checks while preserving score, evidence URI, observed time,
  and freshness metadata.
- The focused specification passed six tests. This completes `P6-12` and
  `P6-13`; provider-backed parity remains open as `P6-14`.
- Release-commit validation passed the complete 186-test, 33-suite SIE test
  suite with 72 generated Scala sources reused.

Provider-backed federation parity recorded on 2026-07-21 JST:

- `run-generic-federation-smoke.sh` starts the KS-14 Fuseki and
  Chroma-compatible stores, checks readiness, and explicitly executes the
  provider-backed generated-ActionCall specification. The suite is canceled
  during normal discovery unless its dedicated environment gate is enabled.
- The non-BoK fixture passed replacement, fresh-runtime inspection,
  source-scoped query, RDF explanation, healthy status, rebuild followed by
  retrieval, removal, and fresh-runtime absence checks as one test. It ended
  with `SIE_GENERIC_FEDERATION_PROVIDER_OK`.
- The first run exposed physical provider mutation values (`replaced`) through
  the federation response. `KnowledgeFederationRuntime` now maps successful
  RDF and Vector lifecycle outcomes to provider-neutral `ready` and failed
  outcomes to `degraded`, while retaining physical SPI results internally.
- The KS-14 Fuseki initialization container now addresses the Compose service
  name by default instead of its own loopback interface. This makes clean
  `start-stores.sh` runs terminate after seed inspection or loading.
- Release-commit validation passed 186 normal tests in 34 suites; the one
  provider-backed suite was canceled by design in that mode and had already
  passed once through the dedicated runner.
- Validation used 72 generated Scala sources and explicit
  `COZY_RUNTIME_DEV_DIR=/Users/asami/src/dev2025/cozy` because the declared Cozy
  artifact route still has the previously recorded binary-linkage failure. The
  dedicated runner now requires this input and fails before starting stores if
  it is absent. This completes `P6-14`; artifact-route repair remains required
  by Phase 6 closure.

textus-bok CAR baseline recorded on 2026-07-21 JST:

- Cozy scaffold created `/Users/asami/src/dev2026/textus-bok` as an independent
  CAR with canonical `project.yaml`, CML, handwritten factory, generated-source
  boundary, executable specification, README, strategy, phase ledger, and
  standard `ai/directive` setup.
- Scaffold validation exposed three Cozy defects: operation-local input VALUE
  generation, implicit `OperationResult` dependence, and obsolete sbt-cozy
  metadata packaging. The Cozy template now generates canonical typed inputs,
  explicit command/query input kinds, self-contained result VALUEs, behavior
  style specifications, sbt-cozy `0.1.15-SNAPSHOT`, and `cozy --runtime` using
  `project.yaml`'s `build.cozyVersion`.
- `cozy.modeler.ModelerScaffoldSpec` passed all 14 tests after the correction.
- The complete Cozy suite passed 637 tests in 55 suites with 2 canceled. Its
  `cozy/generate-smoke` scripted test scaffolded a custom CAR and passed the
  generated test, model-metadata and ABI-manifest checks, and CAR packaging.
- After rebuilding the declared Cozy `0.3.0-SNAPSHOT` artifact against the
  current SimpleModeler ABI, the normal `sbt --batch test cozyBuildCAR` route
  generated 17 Scala sources, passed one test in one suite, and built
  `/Users/asami/src/dev2026/textus-bok/target/textus-bok-0.1.0-SNAPSHOT.car`
  without a development-directory override.
- The scaffold intentionally declares sbt-cozy `0.1.15-SNAPSHOT` for the
  current metadata packaging contract. Publishing that plugin is owned by the
  release track and is not claimed as completed Phase 6 work.
- This completes `P6-20`. BoK-owned model definition is the next boundary as
  `P6-21`; source normalization and SIE publication remain open.

textus-bok domain-model boundary recorded on 2026-07-21 JST:

- The CML now defines typed source replacement plus term search/explanation and
  CAR/SAR existence search/lookup contracts. Terminology, source generation,
  attributable evidence, matching, warnings, and existence-only component
  references are explicit BoK-owned models.
- Component references intentionally exclude CBD-owned capabilities,
  dependencies, operations, compatibility, manuals, and usage guidance.
- The primary component keeps all five operations outside MCP Ready policy;
  `P6-30` and `P6-31` remain responsible for publishing the four read tools.
- `sbt --batch test cozyBuildCAR` reused 38 generated Scala sources, passed 5
  tests in 2 suites, and built
  `/Users/asami/src/dev2026/textus-bok/target/textus-bok-0.1.0-SNAPSHOT.car`.
- This completes `P6-21`. CNCF resource DSL source reading and deterministic
  normalization are the next boundary as `P6-22`.

textus-bok resource normalization recorded on 2026-07-21 JST:

- `BokSourceReader` resolves the logical source manifest and all child metadata
  exclusively through `ExecutionContext.resources`; safe relative references
  are enforced by the CNCF resource DSL.
- Structured glossary metadata becomes typed, evidence-bearing `BokTerm`
  values. The canonical CNCF component repository index becomes deterministic,
  existence-only CAR/SAR references without reading rendered pages or archives.
- Executable specifications cover metadata-only normalization, unsupported
  schemas, absolute child rejection, empty recognized sources, deterministic
  ordering, duplicate identity rejection, and absence of filesystem/HTML
  dependencies.
- Normal `sbt --batch test cozyBuildCAR` resolution used CNCF
  `0.5.1-SNAPSHOT`, reused 38 generated Scala sources, passed 10 tests in 3
  suites, and built
  `/Users/asami/src/dev2026/textus-bok/target/textus-bok-0.1.0-SNAPSHOT.car`.
- Normal CAR lint reported no failure. The missing released ABI baseline and
  SNAPSHOT sbt-cozy dependency remain release-readiness warnings.
- This completes `P6-22`. Generic SIE component-contract publication and
  replacement are the next boundary as `P6-23`.

textus-bok federation publication recorded on 2026-07-21 JST:

- `project.yaml` declares the exact SIE `0.2.0-SNAPSHOT` development coordinate
  and a CAR ABI dependency range of `[0.2.0,0.3.0)`. The generated CAR ABI
  manifest contains the same component dependency.
- `BokFederationPublisher` deterministically maps each normalized term and
  existence-only component reference to provider-neutral documents and
  assertions, deduplicates attributable evidence, and invokes generated
  `KnowledgeFederation.replaceDataset` through the SIE component in the current
  subsystem.
- No SIE runtime or RDF/Vector provider API is imported. Missing SIE composition
  fails as a structured service-unavailable result rather than falling back to
  concrete storage.
- `BokFederationPublicationSpec` proves identical-generation retry, complete
  next-generation replacement, stale document/assertion/evidence removal, and
  absent-SIE failure against the generated SIE service contract.
- Complete `sbt --batch test cozyBuildCAR` validation passed 12 tests in 4
  suites, reused 38 generated Scala sources, and rebuilt
  `/Users/asami/src/dev2026/textus-bok/target/textus-bok-0.1.0-SNAPSHOT.car`.
  Normal CAR lint reported no failure and retained the known ABI-baseline and
  SNAPSHOT-plugin release-readiness warnings.
- The SIE JVM SNAPSHOT used for compile-contract validation was installed with
  `sbt --batch publishM2`; this is a development dependency route, not public
  CAR publication.
- This completes `P6-23`. Domain matching and replacement parity are the next
  boundary as `P6-24`.

textus-bok matching parity recorded on 2026-07-21 JST:

- `BokKnowledgeCatalog` owns typed BoK generations and commits a replacement
  only after generic SIE publication reports `complete`; degraded publication
  retains the previous complete generation.
- Exact term and component-reference matches remain distinct from semantic
  candidates. Candidate document identities and scores are obtained through
  generated SIE `SemanticRetrieval.query` component calls, without importing
  SIE runtime or provider SPI types. Dataset and source identity remain part of
  candidate attribution, and bounded overfetch prevents unrelated generic
  results from causing a false BoK no-match after domain filtering.
- Ambiguity, conflict, insufficient-evidence, and no-match are classified
  before result limiting, and complete generation replacement removes stale
  typed records.
- `sbt --batch test` passed 14 tests in 5 suites. The matching specifications
  cover exact and candidate results, ambiguity, conflict,
  insufficient-evidence, no-match, source replacement, stale removal, and
  retention of the last complete generation after degraded publication.
- This completes `P6-24`. Operator and developer documentation is the next
  boundary as `P6-25`.

textus-bok operational documentation recorded on 2026-07-21 JST:

- The packaged reference manual defines ownership, required SIE composition,
  operation contracts, metadata source schema, complete replacement, matching
  states, failures, and provider-independent limits.
- The packaged operator guide provides a metadata-only first-success path,
  generation replacement workflow, term and component-reference use,
  troubleshooting, current MCP deny state, and CBD Support handoff.
- The repository developer guide fixes the CNCF resource DSL, generated API,
  candidate identity, bounded overfetch, MCP policy, and executable
  specification rules for future changes.
- README and a complete textus-bok Phase 3 ledger provide public navigation.
  The documents explicitly avoid claiming MCP availability before P6-30 and
  P6-31 and permanently keep source replacement outside MCP.
- `sbt --batch test cozyBuildCAR` passed 14 tests in 5 suites, archive
  inspection confirmed both packaged manuals, and normal plus portable Cozy CAR
  lint reported no failure. Runtime `meta.help` remains explicitly unverified
  because the launcher could not resolve a compatible `main-target` runtime
  after project development mode was disabled.
- This completes `P6-25`. Typed terminology MCP publication is the next
  boundary as `P6-30`.

textus-bok terminology MCP publication recorded on 2026-07-21 JST:

- `BokPrimaryComponent` uses operation-level readiness for only
  `BokRetrieval.searchTerms` and `BokRetrieval.explainTerm`; the service is not
  broadly MCP ready.
- CNCF `McpToolCatalog` projects exactly
  `Bok.BokRetrieval.searchTerms` and `Bok.BokRetrieval.explainTerm` with their
  generated typed input schemas. Source replacement and component-reference
  reads remain absent.
- The projected operations retain `SearchTermsResponse` and
  `ExplainTermResponse`; existing domain specifications prove typed terms,
  match state, and attributable evidence.
- This completes `P6-30`. Existence-only component-reference MCP publication
  is the next boundary as `P6-31`.

textus-bok component-reference MCP publication recorded on 2026-07-21 JST:

- Operation-level readiness now includes
  `BokRetrieval.searchComponentReferences` and
  `BokRetrieval.getComponentReference` without making the service broadly
  ready.
- CNCF `McpToolCatalog` verifies their generated typed input schemas and
  `ComponentReferenceSearchResponse` / `ComponentReferenceLookupResponse`
  outputs. Existing domain specifications prove that returned references carry
  only existence identity and evidence, with no CBD-owned detail.
- The catalog now contains exactly four BoK read tools and still excludes
  `replaceKnowledgeSource`.
- This completes `P6-31`. CAR/SAR narrowing and mutation denial are the next
  boundary as `P6-32`.

textus-bok MCP policy denial recorded on 2026-07-21 JST:

- `BokMcpProjectionSpec` applies CNCF component configuration and verifies the
  resulting catalog through `McpToolCatalog` and invocation through
  `McpJsonRpcAdapter`.
- Naming `BokRetrieval.replaceKnowledgeSource` in unrecognized enable-like
  configuration cannot publish it, and a direct `tools/call` receives JSON-RPC
  invalid params (`-32602`).
- Recognized operation, service, and global disable controls remove only
  already-declared read tools and cannot broaden publication.
- This completes `P6-32`. A temporary migration SAR proving deterministic,
  collision-free old/new operation parity is the next boundary as `P6-33`.

Temporary BoK migration SAR evidence recorded on 2026-07-21 JST:

- SIE now provides `SemanticIntegrationFederationApi` from canonical CML, and
  `textus-bok` requires its generated socket. BoK replacement and semantic
  candidate lookup both use that Component API rather than cross-CAR action
  classes.
- `textus-bok` declares the SIE implementation coordinate as a build-time
  `provided` dependency, so its CAR does not duplicate SIE Component API
  classes. The CAR ABI dependency remains authoritative for runtime assembly.
- `BokFederationPublicationSpec` verifies replacement, retry, generated API
  query, stale removal, and structured failure without SIE against real
  in-memory SIE and Scraper components.
- `scripts/check-bok-migration-sar.sh` built SIE, BoK, and Scraper CARs, started
  CNCF `0.5.1-SNAPSHOT`, loaded one canonical metadata superset through both
  ingestion paths, and reported `BOK_MIGRATION_SAR_OK` and
  `BOK_MIGRATION_SAR_LIFECYCLE_OK`.
- The shared `/mcp` catalog exposed four old/new operation pairs. Tool order was
  deterministic, identities were collision-free, input schemas matched, and
  term/component semantic projections matched.
- Final validation passed 186 SIE tests in 34 suites with one explicitly
  opt-in provider-backed test canceled, and 16 BoK tests in six suites. Both
  `sbt --batch test cozyBuildCAR` runs produced their `0.2.0-SNAPSHOT` and
  `0.1.0-SNAPSHOT` CARs respectively.
- Normal CAR lint reported no failure for either CAR. The only residual
  warnings are the absent released ABI baseline and the intentionally selected
  development `sbt-cozy 0.1.15-SNAPSHOT`. Archive inspection confirmed that
  the BoK CAR contains no duplicated SIE Component API class.
- This completes `P6-33`. Supported consumer migration is the next boundary as
  `P6-34`; SIE BoK removal and the final generic MCP gate remain later work.

BoK Codex consumer migration slice recorded on 2026-07-21 JST:

- `textus-bok/examples/bok-codex-sar` composes SIE, BoK, and Scraper from
  current CARs and disables the four transitional SIE BoK MCP operations at the
  SAR boundary.
- Its launchd-managed local server passed metadata-only replacement and a live
  BoK terminology call on CNCF `0.5.1-SNAPSHOT` at the SIE standard endpoint
  `http://127.0.0.1:18005/mcp`, reporting
  `BOK_CODEX_SAR_OK` with four BoK tools and zero legacy SIE BoK tools.
- The global Codex configuration now allowlists SIE's three generic reads on
  the SIE endpoint and the four BoK-owned reads on the BoK endpoint. The stale
  SIE smoke endpoint is disabled.
- `P6-34` remains open: CBD Support's old SIE BoK consumer and remaining
  supported scripts/fixtures still require migration before SIE removal.

SIE local demo consumer migration slice implemented on 2026-07-21 JST:

- `scripts/demo/run-local-mcp-demo.sh` is now a compatibility launcher for the
  operational SAR owned by `textus-bok`; it no longer starts a standalone SIE
  process or invokes SIE's transitional BoK operations.
- The launcher defaults to SIE's standard port `18005`, preserves explicit
  lifecycle actions, and successfully delegated `status` to the running BoK
  SAR.
- The README first-success path now names the four BoK-owned MCP reads and the
  zero-legacy-tool probe result. Provider-backed smoke and CBD Support consumers
  remain open under `P6-34`.

Provider-backed BoK SAR migration slice verified on 2026-07-21 JST:

- SIE's operational default port is consistently `18005` across local,
  launchd, KS-14, Docker, smoke, demo, and operator documentation surfaces.
- The BoK SAR runner now makes its owned current-CAR directory the descriptor's
  sole component search repository. A same-version SIE CAR in
  `~/.cncf/local/repository` can no longer shadow the current build; this was
  verified after the stale CAR was shown to lack RDF literal object typing.
- `run-ki10-smoke.sh` now starts the BoK-owned SAR with Fuseki and Chroma,
  verifies four BoK tools and zero transitional SIE BoK tools, and reports
  `BOK_CODEX_SAR_OK` with `rdf=fuseki` and `vector=chroma`.
- The HtmlIndexer probe now replaces metadata through Textus BoK, proves that
  metadata-only replacement performs no HTML fetch or HTML dataset mutation,
  and then verifies the explicit SIE `indexHtmlSite` administration command.
- The complete stores-only lifecycle reported `SIE_HTML_INDEX_BOUNDARY_OK` and
  `KI10_SMOKE_OK`. `P6-34` remains open for trial, packaged-demo, and other
  supported consumers that still invoke transitional SIE BoK operations.

Operational trial migration implemented on 2026-07-21 JST:

- `start-trial.sh` now starts the Textus BoK-owned SAR on SIE's standard
  `18005` endpoint instead of a standalone SIE process. Its owned launchd job
  is stopped through the BoK runner rather than by unmanaged PID termination.
- The actual-BoK probe replaces metadata through `BokRetrieval` and requires
  the composed catalog to contain three generic SIE reads and four BoK-owned
  reads, with no transitional SIE BoK operations.
- The trial passes CNCF's advancing offset clock to both the BoK/SIE SAR and
  CBD Support. BoK existence discovery and CBD usage detail remain independent
  MCP calls in the representative handoff.
- A live generated-BoK trial ran with CNCF offset time
  `2026-07-28T09:00:00+09:00`, Fuseki, and Chroma. It reported two terms, one
  CAR, one SAR, `BOK_ACTUAL_KNOWLEDGE_SMOKE_OK`, and the CBD usage handoff
  `nict-knowledgehub:car@0.1.0-smoke`.
- An independent `check-trial.sh` invocation reported
  `BOK_SIE_OPERATIONAL_SMOKE_TRIAL_OK`, proving that the owned BoK HTTP,
  BoK/SIE SAR, and CBD launchd jobs survive the starting shell. The stop
  command removed all three jobs while retaining the shared stores.
- `P6-34` remains open for packaged-demo and other supported consumers that
  still invoke transitional SIE BoK operations.

Packaged CAR/SAR consumer migration verified on 2026-07-21 JST:

- `run-packaged-car-mcp-demo.sh` now publishes byte-equal SIE, BoK, and scraper
  CARs to the local warehouse, packages the BoK-owned subsystem descriptor as a
  SAR, and activates the packaged artifacts through one CNCF `component-dir`.
- The packaged lifecycle uses SIE's standard port `18005`; the former `19536`
  packaged default has been removed.
- The route probe now treats BoK as the SAR primary documentation boundary,
  verifies eight generic-SIE/BoK OpenAPI operations, and requires exactly three
  generic SIE plus four BoK-owned component MCP tools.
- The live Fuseki/Chroma run reported `SIE_PACKAGED_CAR_ROUTES_OK`,
  `BOK_CODEX_SAR_OK` with four BoK and zero transitional SIE BoK tools, and
  `SIE_PACKAGED_CAR_MCP_OK`. Both provider datasets and the owned CNCF
  container were removed afterward while reusable stores remained running.
- `P6-34` remains open only for other active consumers that still invoke the
  transitional SIE BoK surface.

Generic SIE extraction and representative SAR recorded on 2026-07-21 JST:

- Supported SIE scripts, fixtures, trial configuration, packaged flows, and
  global Codex endpoint configuration now use the BoK-owned operations. The
  old SIE BoK CML operations and types, runtime state, dispatch, fixtures,
  probes, and active executable specifications were removed. Historical phase
  records remain intact.
- SIE MCP discovery now contains only generic `query`, `explain`, and `status`
  reads. Administration and mutation operations remain denied. This completes
  `P6-15`, `P6-34`, and `P6-35`.
- The representative SAR loads CBD Support, `textus-bok`, SIE, and scraper
  CARs from current artifacts. Its baseline exposed 12 CBD Support reads, four
  BoK reads, and three generic SIE reads with stable identities and no
  collisions. The global-disabled, SIE-service-disabled, and
  operation-disabled profiles all narrowed publication as configured.
- The matrix denied 16 non-public operations. The source-ownership probe kept
  BoK domain state in `textus-bok`, CBD catalog observations and usage detail
  in CBD Support, and generic retrieval in SIE. The complete Runtime term to
  CAR existence to CBD usage handoff reported `BOK_CBD_DESIGN_FLOW_OK`.
- All representative runs used SIE's standard endpoint
  `http://127.0.0.1:18005/mcp` and ended with
  `CBD_SIE_SAR_POLICY_MATRIX_OK`. This completes `P6-40`, `P6-41`, and
  `P6-44`.
- Packaging validation found duplicated Component API classes in
  `component/main.jar`. Cozy now partitions descriptor-owned public API
  artifacts into `spi/*-api.jar`; 38 focused Cozy tests passed and rebuilt SIE
  CAR inspection confirmed the partition.
- Runtime assembly also found that a lower-priority same-coordinate repository
  could reload a stale SNAPSHOT CAR. CNCF repository resolution now suppresses
  coordinates already satisfied by any earlier repository; its focused
  repository suite passed 64 tests.
- SIE's extracted suite previously passed 142 tests in 29 suites with one
  intentional provider-backed cancellation, and `textus-bok` passed 18 tests
  in six suites. Normal CAR lint reported no failure for SIE, `textus-bok`, or
  CBD Support; the absent released ABI baseline and development
  `sbt-cozy 0.1.15-SNAPSHOT` remain release-track warnings.
- `cncf-bok-terms` and `cncf-bok-components` were scaffolded under the global
  Codex skill directory and passed the system skill validator. Both skills
  require read-only MCP dependencies and explicitly reject SIE BoK aliases,
  direct HTTP/shell access, and mutation substitution.
- A fresh ephemeral Codex run used only Textus BoK MCP to ground the exact
  `architecture:component` term with definition, match classification, and
  source evidence. This completes `P6-42`.
- A second fresh Codex run found the exact BoK existence identity
  `car:textus-semantic-integration-engine@0.2.0-SNAPSHOT`, passed only name,
  kind, and version to CBD Support, and reported CBD's exact-version detail
  gap, conflicting published `0.1.0` observation, and absent operation and
  dependency metadata without inventing details. This completes `P6-43`.
- The operational BoK SAR was rebuilt as a self-contained archive, selected by
  subsystem name, and live-probed with MCP protocol revision `2025-11-25` on
  SIE's standard endpoint `http://127.0.0.1:18005/mcp`. Closure validation is
  now the next boundary.

Phase 6 closure candidate validation recorded on 2026-07-21 JST:

- Complete repository suites passed for every Phase 6 implementation
  repository: Cozy passed 649 tests in 57 suites with two intentional
  cancellations; CNCF passed 2,216 tests in 320 suites with two cancellations,
  one ignored test, and 59 pending placeholders; CBD Support passed 231 tests
  in 54 suites; SIE passed 142 tests in 29 suites with one explicitly opt-in
  provider-backed test canceled; and `textus-bok` passed 18 tests in six
  suites. No suite aborted or failed.
- Current `sbt --batch test cozyBuildCAR` runs produced
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car` and
  `/Users/asami/src/dev2026/textus-bok/target/textus-bok-0.1.0-SNAPSHOT.car`.
  Normal CAR lint reported no failure for either archive. The absent released
  ABI baseline and development `sbt-cozy 0.1.15-SNAPSHOT` remain explicit
  release-track warnings.
- Generic in-memory behavior is covered by the current SIE suite. The current
  provider-backed KS-14 lifecycle previously passed
  `SIE_GENERIC_FEDERATION_PROVIDER_OK`, `SIE_HTML_INDEX_BOUNDARY_OK`,
  `KI10_SMOKE_OK`, `SIE_PACKAGED_CAR_ROUTES_OK`, and
  `SIE_PACKAGED_CAR_MCP_OK` from the Phase 6 artifacts. The representative SAR
  passed `CBD_SIE_SAR_POLICY_MATRIX_OK` and `BOK_CBD_DESIGN_FLOW_OK` with 12
  CBD Support reads, four BoK reads, three generic SIE reads, and 16 denied
  non-public operations.
- A final live probe on SIE's standard endpoint
  `http://127.0.0.1:18005/mcp` listed four BoK reads and three generic SIE
  reads. SIE status was `healthy` with `in-memory-rdf`, `in-memory-vector`, and
  `lexical`; BoK returned exact `architecture:component` terminology with its
  source evidence. No legacy SIE BoK operation was published.
- The validated implementation commits are Cozy `2083680`, CNCF `528ea31f`,
  CBD Support `90b6350`, SIE `dd4c0b2` plus evidence commit `1f20551`, and
  `textus-bok` `53c678d` plus evidence commit `9d67f0f`. Unrelated dirty work
  remaining in Cozy, CNCF, and CBD Support is outside the Phase 6 change set
  and was not staged or modified by this closure.
- Public SIE and BoK CAR publication, released ABI baselines, and replacement
  of development SNAPSHOT prerequisites remain owned by the later release
  track. Phase 6 does not claim those deferred outcomes.
- At this closure-candidate checkpoint, `P6-50` through `P6-52` and `P6-55`
  were satisfied. `P6-53` and `P6-54` remained open until the final status
  documentation was aligned, the candidate received a clean `cncf-review`,
  and its repository-local release commit was created.

Final Phase 6 closure recorded on 2026-07-21 JST:

- Closure evidence was committed as SIE `8347e53` after `git diff --check`,
  normal CAR lint, complete cross-repository tests, current CAR builds, and
  live standard-port verification passed.
- Final review found no actionable behavioral, naming, documentation,
  executable-specification, generated-surface, or ownership inconsistency in
  the Phase 6 closure changes. The two normal CAR lint warnings remain solely
  deferred release-track prerequisites.
- Strategy, phase ledger, checklist, README, operator guidance, global
  `cncf-bok-*` skills, and generated public surfaces now agree that SIE owns
  generic knowledge federation, `textus-bok` owns BoK terminology and
  CAR/SAR existence, and CBD Support owns component detail and usage guidance.
- Every Phase 6 checklist item is complete. Phase 6 is DONE; no Phase 7
  implementation is started by this closure.
