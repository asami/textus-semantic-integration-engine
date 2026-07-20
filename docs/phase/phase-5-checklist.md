# Phase 5 Checklist

This checklist is the authoritative state ledger for Phase 5: Product
Integration and Runtime Hardening.

State meanings:

- `[x]`: completed and supported by evidence.
- `[ ]`: open within Phase 5 scope.

No checklist item is removed after introduction. Smoke findings may add items or
consolidate them while retaining every original identifier.

Closure condition:

- every item below is `[x]`;
- ABI, composition, hardening, migration, and release-readiness evidence is
  recorded in `phase-5.md`;
- final tests, CAR build, runtime workflows, strict lint, and publish-readiness
  evidence is recorded with commands, dates, counts, artifacts, and warnings.

## Planning and Entry Gate

- [x] `P5-01` Purpose, principles, subphases, repository boundaries, non-goals,
  verification plan, and closure basis are recorded in `phase-5.md`.
- [x] `P5-02` Phase 4.5 is DONE with every smoke checklist item checked and no
  unresolved `P0` or `P1` finding.
- [x] `P5-03` Every smoke finding is represented by an existing Phase 5 item,
  an added item, or an explicit backlog destination.
- [x] `P5-04` SIE, Cozy, sbt-cozy, CNCF, and CBD Support ownership boundaries
  are explicit before implementation starts.

## Canonical Full-Surface CAR ABI

- [x] `P5-10` Cozy generates the current ABI from canonical CML/model metadata
  rather than from handwritten SIE JSON or generated Scala parsing.
- [x] `P5-11` The ABI contains complete component, service/operation signature,
  request/response type, entity-field, and dependency-range surfaces.
- [x] `P5-12` sbt-cozy writes `target/cozy/abi-manifest.json`, passes it to
  packaging, and the CAR embeds byte-equivalent content.
- [x] `P5-13` Released ABI manifests can be retained under
  `src/main/car/<version>/abi-manifest.json` and compared with qualifier-aware
  SemVer rules.
- [x] `P5-14` Project-root and CAR lint report neither missing-current nor
  skeletal-surface ABI warnings; only a documented first-release
  missing-baseline allowance may remain before the first published baseline.

## Textus Product Composition

- [x] `P5-20` One SAR loads SIE and `textus-cbd-support` as distinct main
  components without merging their knowledge ownership.
- [x] `P5-21` CNCF exposes both components' MCP-ready tools through shared
  `/mcp` with stable identities and deterministic collision handling.
- [x] `P5-22` Service/operation policy and CAR/SAR disable controls can narrow
  publication but cannot expose denied administration or ingestion operations.
- [x] `P5-23` A live design flow grounds terminology in SIE, discovers a
  reference, and obtains component details and usage evidence from CBD Support.
- [x] `P5-24` SIE MCP responses remain reference-only for CAR/SAR components and
  CBD Support remains usable without copying SIE internal storage.

## Runtime and Provider Hardening

- [x] `P5-30` Provider timeout, retry, backoff, and circuit-breaker policies are
  configurable, bounded, and covered by deterministic tests.
- [x] `P5-31` Ready, degraded, unavailable, and recovered transitions preserve
  runtime availability and expose actionable diagnostics.
- [x] `P5-32` RDF/Vector dataset replacement remains source-owned and
  idempotent across partial failures, retries, rebuilds, and cleanup.
- [x] `P5-33` Credential, secret, TLS, and outbound-origin policy is documented
  and validated without leaking sensitive values.
- [x] `P5-34` Structured logs, metrics, and CallTree/diagnostic correlation make
  provider and retrieval failures observable with sensitive-data controls.
- [x] `P5-35` Query limits, chunking, capacity, rebuild, and production
  embedding configuration have documented operational bounds.

## Standalone SIE Migration

- [x] `P5-40` Former standalone operations map to current CAR operations,
  explicit administration commands, or documented removals.
- [x] `P5-41` Representative Fuseki graphs and Chroma collections can be moved
  or rebuilt with stable source/dataset identity and verification evidence.
- [x] `P5-42` RDF ingest, Vector ingest, and optional HtmlIndexer procedures use
  the new administration boundary and preserve metadata-only defaults.
- [x] `P5-43` Configuration, credentials, startup, staged rollout, coexistence,
  rollback, and cleanup are covered by an operator migration guide and dry run.
  The guide and isolated lifecycle have live KS-14 evidence.
- [x] `P5-44` Breaking changes and the absence of exact standalone query-response
  compatibility are explicit.

## Release Readiness

- [x] `P5-50` Dependency versions and CNCF runtime compatibility ranges are
  audited, with unresolved SNAPSHOT/publication prerequisites identified.
- [x] `P5-51` Strict CAR lint and ABI compatibility lint pass with only explicitly
  allowed first-release baseline and development-toolchain notes.
- [x] `P5-52` Complete tests, `cozyBuildCAR`, all three Phase 4 modes, and the
  multi-component composition workflow pass from current artifacts.
- [x] `P5-53` Manual, user guide, Help, OpenAPI, MCP, descriptors, catalog
  metadata, provider operations, and migration guidance agree.
- [x] `P5-54` CAR public-release readiness is assessed and explicitly deferred
  to the post-Phase-5 release track without publishing the CAR. The retained
  prerequisites and manual/skill procedure are recorded in `phase-5.md`.
- [x] `P5-55` Final Phase 5 evidence records commands, dates, test counts,
  artifact paths, ABI status, runtime evidence, residual warnings, and the
  explicit deferred-publication ownership decision.
