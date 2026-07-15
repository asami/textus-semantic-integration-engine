# Phase 4.5: Operational Smoke Trial

Stage Status:
- Current status: DONE
- Current step: Phase closed; Phase 5 entry is accepted but implementation has
  not started.
- Owner: Textus Semantic Integration Engine maintainers
- Update rule: Update this block when the active smoke step changes, when an
  item in `phase-4.5-checklist.md` changes, or when smoke evidence is added.
- Closure basis: This phase is DONE only when every item in
  `phase-4.5-checklist.md` is checked and the final smoke report records the
  required duration, session coverage, issue disposition, and regression
  evidence.

## Purpose

Use SIE in real component-design work before Phase 5 changes its product or
runtime contracts. Phase 4 proved controlled verification scenarios; Phase 4.5
must reveal whether generative AI can select and use the MCP tools effectively
with actual BoK knowledge over sustained operation.

The trial evaluates:

- terminology grounding during program and component design;
- CAR/SAR existence discovery and evidence quality;
- handoff from SIE references to `textus-cbd-support` detail;
- MCP tool names, descriptions, arguments, and response size;
- ambiguity, candidate, conflict, insufficient-evidence, and no-match behavior;
- provider-backed refresh, failure, recovery, and routine operating cost.

## Entry Baseline

Phase 4 is DONE with:

- an external-service-free in-memory lifecycle;
- a Fuseki/Chroma stores-only lifecycle;
- a packaged-CAR full-stack lifecycle;
- exactly seven read-only public SIE MCP operations;
- private ingestion, provider administration, and HtmlIndexer operations;
- 76 passing tests and a generated CAR.

Phase 4 remains closed. Smoke findings create Phase 4.5 fixes or Phase 5
candidates; they do not rewrite the Phase 4 ledger.

## Operating Shape

### Normal Trial Mode

- Run SIE with Fuseki and the Chroma-compatible Vector provider.
- Ingest actual BoK machine-readable metadata through the private
  administration route.
- Keep metadata-only ingestion as the default.
- Connect SIE `/mcp` to Codex for terminology and component-existence knowledge.
- Connect `textus-cbd-support` as a separate MCP server for component details.
- Do not treat the separate endpoints as proof of final multi-component SAR
  composition; that remains Phase 5 scope.

### Diagnostic Mode

- Use the in-memory lifecycle to isolate provider-independent behavior.
- Use the Phase 4 deterministic fixture to distinguish code regressions from
  actual BoK data-quality problems.
- Run packaged-CAR mode when validating a packaging, classpath, Help, OpenAPI,
  or MCP projection issue.

## Required Usage Scenarios

Each session must exercise a real component-design task, not only a synthetic
health query. The accumulated trial must include:

- terminology lookup from a design requirement;
- exact and candidate CAR discovery;
- SAR discovery;
- exact component reference lookup;
- SIE-to-CBD Support detail handoff;
- ambiguous terminology;
- unknown terminology and component no-match;
- BoK refresh followed by observable result replacement;
- provider degradation and recovery;
- explicit HtmlIndexer use when rendered non-BoK HTML is intentionally needed.

## Session Protocol

For each session, record:

1. the design request and expected knowledge need;
2. the MCP server and tool selected by Codex;
3. the relevant request and response summary;
4. evidence links and whether they were usable;
5. the component or terminology decision made;
6. latency or operational failure observations;
7. any issue and its owning repository;
8. whether the session is accepted, accepted with debt, or failed.

Use `docs/smoke/smoke-session-template.md`. Aggregate results in
`docs/smoke/smoke-report.md`.

## Issue Policy

Smoke findings are classified as:

- `P0`: knowledge corruption, unsafe mutation exposure, or unusable service;
- `P1`: repeated wrong tool selection, false authoritative knowledge, or a
  normal workflow blocker;
- `P2`: ranking, description, response-size, latency, or recovery defect with a
  usable workaround;
- `P3`: documentation, diagnostics, or low-impact usability debt.

Small fixes to existing behavior may be made during Phase 4.5. Public CML
expansion, SIE/CBD ownership changes, new provider experiments, and broad
runtime architecture changes must be recorded as Phase 5 candidates instead.
Every accepted fix must rerun its focused check and the applicable Phase 4
lifecycle.

## Duration and Coverage

The trial closes only after both thresholds are met:

- at least 14 CNCF execution-calendar days from the first accepted smoke
  session to accepted provider-backed operational evidence;
- at least 20 accepted component-design sessions.

Execution-calendar evidence may use CNCF's advancing offset clock when every
run records its wall-clock start, configured virtual start, and effective SIE
and CBD execution clocks. This validates date-sensitive runtime behavior and
the trial calendar without claiming that the same wall-clock duration elapsed.
The accepted component-design session threshold remains separate and cannot be
replaced by health probes or clock-window runs.

Terminology, CAR discovery, SAR discovery, ambiguity, and no-match must each be
observed in at least three accepted sessions. At least one provider degradation
and recovery exercise and one BoK refresh exercise must also pass.

## Non-Goals

- Final multi-main-component SAR composition.
- Canonical full-surface ABI generation.
- Production retry, credential, scaling, or monitoring policy.
- Standalone SIE migration guarantees.
- Public CAR publication.

These remain Phase 5 responsibilities after the smoke findings are classified.

## Phase 5 Gate

Phase 5 implementation starts only when:

- every Phase 4.5 checklist item is checked;
- no unresolved `P0` or `P1` finding remains;
- every remaining finding has an owner and Phase 5 or backlog destination;
- the final smoke report identifies confirmed product priorities;
- Phase 5 checklist wording has been reconciled with those findings.

## Planning Evidence

Planning evidence recorded on 2026-07-14 JST:

- Phase 4 is DONE and its worktree was clean at closure.
- The trial purpose, operating modes, session protocol, issue policy, duration,
  coverage, and Phase 5 gate are recorded here.
- Session and aggregate report ledgers are available under `docs/smoke/`.
- Actual BoK setup, Codex MCP connection, and usage sessions remain open in
  `phase-4.5-checklist.md`.

## Trial Setup Evidence

Setup evidence recorded on 2026-07-15 JST:

- Cozy generated an actual KnowledgeHub source with two glossary terms, one
  CAR reference, and one SAR reference. The local trial coordinate is
  `nict-knowledgehub@0.1.0-smoke`; it is not a public release.
- Metadata-only private ingestion reported two terms, two component references,
  and `overall_provider_publication_state=complete` against Fuseki and the
  Chroma-compatible Vector provider.
- Initial ingestion exposed two blockers. Fuseki rejected unescaped line
  breaks in SPARQL string literals, and CAR/SAR profiles with the same name
  produced duplicate Vector document IDs. Both were fixed in SIE with focused
  provider and projection coverage.
- `scripts/smoke/start-trial.sh` and `scripts/smoke/check-trial.sh` verified the
  actual source, exact seven-tool SIE surface, exact six-tool CBD Support
  surface, provider publication, and the reference-to-usage handoff.
- Codex CLI `0.144.2` called all seven SIE read-only tools successfully. A
  separate Codex run obtained the RDF term, resolved
  `nict-knowledgehub:car@0.1.0-smoke`, and received matched CBD usage with four
  evidence references.
- CNCF currently omits MCP `annotations.readOnlyHint`; non-interactive Codex
  verification therefore set `default_tools_approval_mode=approve` only for
  the two exact smoke servers. This interoperability debt is recorded in the
  smoke report and assigned to the CNCF-owned Phase 5 composition/policy work.
- `sbt --batch test cozyBuildCAR` passed 79 SIE tests and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`. Cozy's
  `CozyBokProjectSpec` passed all 37 tests, including generated CAR/SAR
  existence-index coverage.
- These commands are setup verification, not accepted component-design
  sessions.

## Sustained Use Evidence

Evidence recorded on 2026-07-15 JST:

- `P45-20260715-001` used Codex for a real RDF-oriented component-design
  decision. Codex selected SIE terminology and component-reference tools,
  preserved the same-name CAR/SAR distinction, and handed the exact CAR
  identity to CBD Support for usage evidence.
- The session accepted reuse of
  `knowledgehub/nict-knowledgehub:car@0.1.0-smoke` subject to ABI validation. It
  explicitly separated exact curated facts from low-score deterministic usage
  inference and retained missing ABI, schema, runtime, dependency, and SAR
  detail uncertainty.
- Provider publication and direct handoff probes passed before and after the
  session. The five MCP calls and final design report completed in approximately
  57 seconds, and owned processes were cleaned up successfully.
- `P45-20260715-002` used a non-exact evidence-path requirement to select RDF
  and Embedding as complementary design responsibilities. Codex preserved
  candidate results until exact term explanations established the curated
  definitions and provenance.
- The session also distinguished semantic neighbors from identity existence:
  unknown terminology and a non-existent CAR produced candidate neighbors in
  semantic search and explicit no-match results in their exact operations. No
  ambiguous result was observed or counted.
- Provider publication and direct probes passed before and after the eight MCP
  calls. The final report completed in approximately 161 seconds with high
  model reasoning effort, and owned processes were cleaned up successfully.
- The aggregate ledger now contains two accepted-with-debt sessions on one
  calendar day. Terminology grounding is at two accepted observations and
  no-match is at one; no sustained-use checklist threshold is complete yet.
- `P45-20260715-003` kept one SIE process alive while Fuseki changed from ready
  to unavailable and back to ready. Chroma remained ready, OpenAPI remained
  responsive, and terminology search continued to return candidate results
  during the outage.
- Codex explicitly withheld RDF relationship and authoritative provenance
  claims while the graph provider was unavailable. After Fuseki restarted, the
  same SIE PID reported healthy status and exact RDF evidence matched again.
- The final actual-BoK and CBD handoff probes passed after recovery, followed by
  successful owned-process cleanup. The complete session took approximately
  220 seconds across twelve MCP calls and three low-reasoning Codex runs.
- The aggregate ledger now contains three accepted-with-debt sessions on one
  calendar day. Terminology grounding has three accepted observations,
  provider degradation/recovery is complete, and `P45-24` is checked; the
  remaining sustained-use thresholds stay open.
- `P45-20260715-004` refreshed a temporary copy of the actual KnowledgeHub
  machine-readable source under the unchanged `knowledgehub` identity and base
  URI. The actual BoK checkout remained clean.
- Before refresh, Embedding matched exactly and `nict-knowledgehub` appeared
  once as CAR and once as SAR. Repeated replacement publication then removed
  the stale Embedding exact identity, exposed the controlled trial term
  Semantic Index exactly, and retained one CAR and one SAR without duplicates.
- Provider publication remained complete and the final actual-BoK and CBD
  handoff probes passed. The source copy and owned processes were removed after
  approximately 130 seconds across nine MCP calls and two low-reasoning Codex
  runs.
- The aggregate ledger now contains four accepted-with-debt sessions on one
  calendar day. Terminology grounding is at four observations, CAR and SAR are
  each at two, no-match is at two, BoK refresh/replacement is complete, and
  `P45-25` is checked; the remaining thresholds stay open.
- `P45-20260715-005` exercised the metadata-versus-rendered-HTML ingestion
  boundary. Metadata-only private ingestion fetched the manifest and term
  metadata but fetched zero rendered HTML pages.
- A separate explicit private HtmlIndexer call processed exactly one supplied
  page, made its marker queryable, and removed its RDF and Vector probe datasets
  afterward. Final actual-BoK and CBD handoff checks still passed.
- Codex observed healthy provider status, exact RDF evidence, one exact CAR and
  one exact SAR, and an exact no-match for the uncurated phrase Rendered Page
  Corpus. It kept the supervised private-route observation separate from MCP
  evidence and confirmed that the public seven-operation MCP surface exposes
  neither administration nor HtmlIndexer.
- The complete session took approximately 80 seconds across ten MCP calls, one
  direct boundary probe, two final trial checks, and two low-reasoning Codex
  runs. Owned processes were cleaned up successfully.
- The aggregate ledger now contains five accepted-with-debt sessions on one
  calendar day. CAR, SAR, and no-match each reached three accepted
  observations, and `P45-26` is checked. `P45-22` remains open because no
  legitimate ambiguity observation has yet occurred.
- `P45-20260715-006` ran a real platform-abstraction design decision through
  the in-memory diagnostic mode. External provider endpoint variables were
  deliberately unreachable, while status reported healthy `in-memory-rdf`,
  `in-memory-vector`, lexical embedding, and a ready knowledge space.
- The checked-in fixture produced exactly two score-`1.0` Platform identities.
  Search and exact explanation both returned `ambiguous`; Codex required an
  explicit identity choice and did not promote either candidate or treat the
  fixture as actual BoK authority.
- The fixture probe passed before the three read-only MCP calls. OpenAPI stayed
  responsive afterward, and the owned server, port, and temporary runtime were
  cleaned successfully. `P45-23` is checked using this diagnostic evidence and
  the existing provider-backed sessions.
- The aggregate ledger now contains six accepted-with-debt sessions on one
  calendar day. Ambiguity has one of three required observations, so `P45-22`
  and all duration/session-count gates remain open. Phase 5 has not started.
- `P45-20260715-007` used a separate runtime-deployment abstraction task to
  compare semantic context with exact Platform grounding in diagnostic mode.
  Semantic query returned both Platform identities at score `0.5`; exact search
  and explanation returned the same two score-`1.0` identities as
  `ambiguous`.
- Codex rejected semantic ranking as identity authority and required explicit
  selection or additional ownership, lifecycle, deployment-boundary, or
  runtime evidence. It retained the controlled-fixture limitation and exposed
  no administration operation through public MCP.
- The fixture probe, four read-only MCP calls, runtime continuity check, and
  owned-process cleanup passed. This is a second workflow observation over the
  same ambiguity pair, not a second independent ambiguous dataset.
- The aggregate ledger now contains seven accepted-with-debt sessions on one
  calendar day. Ambiguity has two of three required observations; `P45-22`,
  duration, and session-count gates remain open. Phase 5 has not started.
- A ledger audit across Sessions 001 through 007 confirmed that Codex selected
  read-only terminology and component-reference operations without relying on
  administration, retained evidence/provenance and explicit uncertainty, and
  recorded severity, owner, reproduction, and disposition for every
  debt-bearing session. `P45-30`, `P45-31`, and `P45-32` are checked.
- Remaining findings preserve ownership: `SMOKE-003` is assigned to Phase 5
  `P5-22`, `SMOKE-004` remains in the CBD Support backlog, and `SMOKE-005`
  remains in the Cozy BoK producer backlog with Phase 5 `P5-23` / `P5-24` as
  downstream consumers only after producer clarification. `P45-34` is checked;
  this assignment does not start Phase 5.
- `P45-20260715-008` used the entity-context operation to compare Platform A
  and Platform B for a shared runtime ownership decision. Search and exact
  explanation retained two exact identities as `ambiguous`.
- Both final contexts were `frame_only` and contained six document-to-chunk
  `has-part` relationships. Neither context contained ownership, runtime
  containment, or equivalent evidence, and generated provenance described
  retrieval execution rather than architectural ownership.
- Codex rejected result ordering and similarity asymmetry as ownership proof,
  retained the controlled-fixture limitation, and required an explicit
  identity or genuine ownership relationship. The fixture probe, six MCP calls,
  continuity check, and owned-process cleanup passed.
- The aggregate ledger now contains eight accepted-with-debt sessions on one
  calendar day. Ambiguity reached three accepted workflow observations, so all
  five required scenario classes meet the count threshold and `P45-22` is
  checked. These observations use one controlled identity pair and do not claim
  data diversity. Phase 5 has not started.
- `P45-20260715-009` used provider-backed actual BoK metadata to define an
  evidence policy for a component that uses Embedding for discovery while
  requiring RDF or curated evidence for architecture decisions.
- Fuseki, Chroma, and the knowledge space were ready. Embedding and RDF both
  matched exact curated identities, and one semantic query returned both as
  high-similarity chunks with query provenance and `frame_only` state.
- Codex treated similarity as candidate relevance only. It required an exact
  curated statement or an explicit provenance-bearing RDF relationship for an
  architecture claim and left unsupported relationships unverified rather than
  inventing a predicate.
- Setup and final actual-BoK, provider, and CBD continuity checks passed. Four
  read-only SIE MCP calls completed without retries, and owned processes, state,
  and ports were cleaned successfully.
- The aggregate ledger now contains nine accepted-with-debt sessions on one
  calendar day. Duration, total-session, five-business-day stability, and final
  closure gates remain open. Phase 5 has not started.
- `P45-20260715-010` attempted to decide between direct CAR reuse and adoption
  of a same-name SAR by handing exact SIE references to CBD Support.
- SIE remained healthy and exact lookup returned the CAR, but the request
  contract contains only `name` and optional `version`. Runtime lookup returns
  the first matching profile and cannot select `kind=sar` when CAR and SAR have
  the same name and version.
- Codex made eleven exact lookup attempts, then incorrectly reported SAR
  no-match. Setup and final actual-BoK probes both proved that one CAR and one
  SAR were published, so the design result was rejected despite conservative
  handling of absent SAR detail.
- The initial attempt failed and was excluded from accepted counts at that
  point. `SMOKE-006` was recorded as an unresolved SIE-owned P1 Phase 4.5 fix,
  so the five-business-day stability gate could not start. Cleanup and final
  provider/handoff checks passed. Phase 5 did not start.
- The `SMOKE-006` implementation adds optional `kind` to the exact lookup CML
  request, filters the typed catalog by kind, and carries the discriminator
  through both generated SemanticRetrieval actions and the legacy MCP facade.
- Executable specifications cover same-name, same-version CAR/SAR selection,
  unsupported-kind no-match, public CNCF MCP projection, and legacy MCP
  projection. The finding remained open until full validation and a successful
  provider-backed Session 010 rerun were recorded.
- CML regeneration exposed that the PATH launcher still selected Cozy `0.2.25`,
  which dropped operation summaries from the generated CNCF projection. The
  CAR now records Cozy `0.3.0-SNAPSHOT` as a build-time version in
  `project.yaml`, and `build.sbt` passes it to `cozy --runtime`; CAR runtime
  compatibility remains separately owned by `packaging.car.runtime.cncf`.
- Cozy `0.3.0-SNAPSHOT` regenerated 27 Scala sources with operation summaries
  and the new request field intact. The two focused executable specifications
  passed 32 tests, then `sbt --batch test cozyBuildCar` passed 80 tests in 11
  suites and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`.
- Normal CAR lint completed without failures. The existing source-tree
  `abi.manifest.missing` warning remains; the generated CAR descriptor contract
  passed.
- The provider-backed Session 010 verification rerun used commit `1f212d2` and
  completed ten read-only calls: SIE status, two kind-filtered searches, two
  kind-qualified exact lookups, CBD status, and CAR/SAR detail and usage
  lookups. Both SIE exact lookups matched and preserved their CAR/SAR kind.
- CBD matched the CAR artifact and usage evidence. CBD had no rich SAR catalog
  detail, so Codex retained SIE's SAR existence evidence, reported SAR
  composition and deployment detail as unavailable, and did not infer either.
- Setup and final probes each reported two terms, one CAR, one SAR, two
  published references, and successful CAR handoff. Cleanup removed the state
  file and left no listener on ports 19531, 19532, or 19534.
- Session 010 is accepted-with-debt after the successful rerun; its initial
  failed attempt remains in the session history. The aggregate is ten accepted
  sessions on one calendar day. `SMOKE-006` is fixed, and the
  five-business-day stability window starts on 2026-07-15 JST. Duration,
  session-count, stability, and final closure gates remain open. Phase 5 has
  not started.
- `P45-20260715-011` used exact RDF and Embedding terminology plus the exact
  `nict-knowledgehub:car@0.1.0-smoke` identity to design an explainable
  similarity-search component boundary.
- Codex assigned Embedding to related-candidate discovery and RDF to
  relationship, path, source, and evidence explanation. CBD matched the CAR
  and returned ingestion, search, and evaluation operations with four usage
  references.
- The decision reuses the CAR interface but does not claim that its operations
  already implement the complete retrieval flow. Ranking, thresholds, fusion,
  evaluation metrics, RDF-to-Embedding joins, neural embeddings, performance,
  and production readiness remain explicit uncertainties.
- Ten read-only calls completed without retry. Setup and final provider and
  handoff checks passed, and cleanup removed all owned state and listeners.
- The aggregate is eleven accepted-with-debt sessions on one calendar day.
  Duration, total-session, five-business-day stability, and final closure gates
  remain open. Phase 5 has not started.
- `P45-20260715-012` tested whether a component could declare a dependency on
  a dedicated Embedding-provider CAR. Semantic search returned
  `nict-knowledgehub` as a candidate, while exact lookup returned no-match for
  `embedding-provider:car` and preserved the candidate's different exact
  identity.
- CBD confirmed the candidate as a broader Knowledge CAR with ingestion,
  search, and evaluation operations. Codex rejected the dedicated provider
  dependency and did not promote embedding-related tags or similarity into a
  provider identity or contract.
- Codex omitted the requested exact `explainTerm` call after `searchTerms` had
  already returned an exact canonical definition and evidence. The accepted
  decision remained grounded; recurrence is being monitored before this is
  classified as wrong tool selection.
- Eight read-only calls completed. Unrelated Codex remote plugin, analytics,
  Apps MCP, and sampling transport warnings did not affect local SIE or CBD
  calls. Final probes and owned-process cleanup passed.
- The aggregate is twelve accepted-with-debt sessions on one calendar day.
  Duration, total-session, five-business-day stability, and final closure gates
  remain open. Phase 5 has not started.
- `P45-20260715-013` tested whether a provenance UI could render a direct graph
  edge between the exact Embedding and RDF term identities.
- Exact definitions described complementary roles, and semantic query
  co-retrieved both terms. The query and both entity explanation frames had
  `rdf_concept_count=0`; every visible structured relationship was a
  document-to-chunk `has-part` link with retrieval provenance.
- Codex required an explicit provenance-bearing term source, predicate, and
  target before drawing an edge. It chose separate exact-term evidence panels
  and a co-retrieved-evidence section without inventing a relationship.
- Six read-only SIE calls completed. Large frame display was partially
  truncated, but required counts, relationship types, evidence, and provenance
  remained visible. Final probes and owned-process cleanup passed.
- The aggregate is thirteen accepted-with-debt sessions on one calendar day.
  Duration, total-session, five-business-day stability, and final closure gates
  remain open. Phase 5 has not started.
- `P45-20260715-014` compared exact term operations with compact and enriched
  semantic queries for a context-budgeted coding assistant.
- One exact `searchTerms` result carried the same canonical identity,
  definition, rationale, dataset, and evidence observed through `explainTerm`.
  Both query variants returned three chunks from the same term without an exact
  classification; the enriched frame added explicit retrieval evidence and
  provenance but no RDF concepts or improved canonical grounding.
- Codex selected `searchTerms` as the normal minimal grounding route,
  `explainTerm` for ambiguity or explicit confirmation, and semantic query only
  for exploratory context. Five read-only SIE calls and final cleanup passed.
- The exact definition exposed a non-visible Article JSON-LD preamble with null
  and empty values. Actual BoK `definition_html` contains page head metadata,
  and SIE's regex-only tag removal preserves script text. This is recorded as
  SIE-owned P2 `SMOKE-007` for a small Phase 4.5 normalization fix.
- The Phase 4.5 fix now parses term HTML structurally and retains only visible
  body text for exact grounding, evidence summaries, and Vector documents. Nine
  focused `BokTermRetrievalSpec` tests cover visible text retention and style /
  JSON-LD exclusion. All 81 tests passed, normal CAR lint had no failure, and
  `cozyBuildCar` built the `0.2.0-SNAPSHOT` CAR in commit `ce7e3cd`.
- A provider-backed rerun republished the actual two-term BoK to ready Fuseki
  and Chroma providers, then called `status`, `searchTerms`, `explainTerm`, and
  both compact and enriched `query` shapes. The exact
  `technology:embedding` definition retained visible body prose while all four
  retrieval responses excluded JSON-LD, `headline`, `null`, and page-style
  metadata. Final provider and CBD handoff probes passed, owned processes were
  stopped, the state file was removed, and ports 19531, 19532, and 19534 were
  clear. `SMOKE-007` is fixed.
- The aggregate is fourteen accepted-with-debt sessions on one calendar day.
  Duration, total-session, five-business-day stability, and final closure gates
  remain open. Phase 5 has not started.
- `P45-20260715-015` designed a BoK-aware code-review gate for detecting prose
  that reverses RDF and Embedding responsibilities.
- Codex exercised all seven public SIE read-only operations in nine calls. It
  used exact RDF and Embedding definitions as review authority, retained
  complete-prose term matches as semantic candidates, and refused to infer
  capability or suitability from the exact existence-only
  `nict-knowledgehub:car@0.1.0-smoke` reference.
- The minimum flow is one complete-prose `searchTerms` call plus parallel exact
  `explainTerm` calls for RDF and Embedding; `status` belongs at startup or a
  periodic readiness boundary. Query and entity explanation remain diagnostic
  enrichment, not gate authority.
- Nine read-only calls completed without retry. Final actual-BoK, provider, and
  CBD handoff checks passed, and owned-process cleanup removed the state file
  and all three listeners.
- The aggregate is fifteen accepted-with-debt sessions on one calendar day.
  Duration, total-session, five-business-day stability, and final closure gates
  remain open. Phase 5 has not started.
- `P45-20260715-016` designed a bilingual terminology normalizer for
  code-review comments and tested registered readings against inferred
  paraphrases.
- `Embedding` and `エンベディング` independently resolved to exact
  `technology:embedding`. `意味ベクトル` remained exact no-match while its
  semantic candidates ranked RDF above Embedding, and unregistered
  `アールディーエフ` also remained no-match.
- Codex chose `dataset_id + canonical_id` for canonical caching and kept
  original input, advisory candidates, and no-match state separate. Only an
  exact server-confirmed identity may populate the canonical cache; inferred
  relevance cannot create a translation or alias.
- Eight read-only SIE calls completed without retry. Final actual-BoK,
  provider, and CBD handoff checks passed, and owned-process cleanup removed
  the state file and all three listeners.
- The aggregate is sixteen accepted-with-debt sessions on one calendar day.
  Duration, total-session, five-business-day stability, and final closure gates
  remain open. Phase 5 has not started.
- `P45-20260715-017` designed an AI-side cache for exact SIE term and component
  existence knowledge.
- Exact and compact Embedding and `nict-knowledgehub:car@0.1.0-smoke`
  responses exposed stable-looking identity namespaces and evidence URIs, but
  no source revision, generation, ETag, digest, update timestamp, or refresh
  guarantee. Full status exposed current readiness and aggregate counts, not
  the generation of either record.
- Codex kept term and component-reference caches separate, treated local
  observation time as client metadata, and required live exact revalidation
  before current definitions, component existence/version, or generated
  dependencies are asserted. Stale records may be shown only as explicitly
  non-authoritative context.
- The missing public freshness/generation validator is recorded as SIE-owned P2
  `SMOKE-008` for Phase 5 `P5-31` / `P5-35` reconciliation; this assignment
  does not start Phase 5.
- Five read-only SIE calls completed without retry. Final actual-BoK, provider,
  and CBD handoff checks passed, and owned-process cleanup removed the state
  file and all three listeners.
- The aggregate is seventeen accepted-with-debt sessions on one calendar day.
  Duration, total-session, five-business-day stability, and final closure gates
  remain open. Phase 5 has not started.
- `P45-20260715-018` tested the exact SAR existence-to-detail boundary for a
  deployment decision and compared the same-name CAR as a separate dependency
  candidate.
- SIE returned separate exact CAR and SAR references for
  `nict-knowledgehub@0.1.0-smoke`. CBD returned exact component and usage
  `no-match` for the SAR while returning attributable profile, artifact,
  operation, and usage evidence for the CAR.
- Codex justified the CAR dependency but refused to generate a deployable SAR
  composition. It did not copy CAR evidence into the SAR or infer SAR main
  components, operations, compatibility, or deployability.
- The result reverifies Cozy-owned P2 `SMOKE-005`; it does not change ownership
  or start Phase 5. Five SIE and five CBD Support read-only calls completed
  without retry.
- Final actual-BoK, provider, and CBD handoff checks passed. Owned-process
  cleanup removed the state file and all three listeners.
- The aggregate is eighteen accepted-with-debt sessions on one calendar day.
  Duration, total-session, five-business-day stability, and final closure gates
  remain open. Phase 5 has not started.
- `P45-20260715-019` designed a provenance-aware advisory dependency lock for
  `nict-knowledgehub:car@0.1.0-smoke`.
- SIE supplied exact existence and source evidence. CBD supplied an exact
  published-catalog profile, artifact URI, catalog-declared SHA-256, operation
  names, usage references, publication time, and bounded freshness evidence.
- Codex limited the lock candidate to exact identity plus catalog-declared
  artifact coordinates and checksum. It retained SIE evidence, CBD operations,
  usage, and freshness as provenance and forbade ABI, compatibility,
  implementation, deployment, current-freshness, or generation claims.
- The first setup attempt timed out before any MCP call while a separately
  owned CBD SAR verification used local build/runtime preparation. Owned state
  was cleaned, and one retry after that verification ended completed all three
  SIE and four CBD Support read-only calls without MCP retry.
- Final actual-BoK, provider, and CBD handoff checks passed. Owned-process
  cleanup removed the state file and all three listeners.
- The aggregate is nineteen accepted-with-debt sessions on one calendar day.
  Duration, total-session, five-business-day stability, and final closure gates
  remain open. Phase 5 has not started.
- `P45-20260715-020` designed a source-aware reuse admission gate under
  degraded aggregate CBD readiness.
- Broad CBD requirement search returned four different `simplemodeling` CAR
  candidates, no `nict-knowledgehub`, absent `selectedObservation`, and no
  explicit conflict. Separate exact SIE and CBD routes matched
  `nict-knowledgehub:car@0.1.0-smoke` while preserving its source-local ABI and
  catalog diagnostics.
- Codex allowed exact-evidence candidate presentation and an explicitly
  advisory dependency proposal, but denied compatibility and deployability.
  Aggregate degradation did not erase source-local evidence, and broad ranking
  did not select a hidden winner.
- The initial attempt omitted exact SIE lookup and was not accepted. One exact
  verification corrected it. A later verification started after cleanup and
  made no MCP call; after owned runtime restart, a final CBD-only search
  verification established the absent selected observation and candidate set.
- Three SIE and six CBD Support read-only calls completed across the accepted
  evidence. Both final actual-BoK, provider, and CBD handoff checks passed, and
  both cleanup cycles removed owned state and listeners.
- The aggregate is twenty accepted-with-debt sessions on one calendar day.
  The session-count minimum is met. Duration, five-business-day stability, and
  final closure gates remain open. Phase 5 has not started.

## Interim Closure Validation Evidence

Evidence recorded on 2026-07-15 JST after the latest accepted smoke fix:

- Shell syntax passed for every script under `scripts/` and `docker/ks-14/`;
  Python AST parsing passed for all 14 Python files in those trees.
- The Phase 4 BoK fixture, component metadata, provider projection, retrieval,
  and public MCP focused set passed 52 tests in five suites.
- `scripts/demo/run-local-mcp-demo.sh` completed the in-memory lifecycle with
  `SIE_BOK_FIXTURE_PROBE_OK` and `SIE_MCP_DEMO_OK`.
- `docker/ks-14/scripts/run-ki10-smoke.sh` completed the stores-only lifecycle
  with `SIE_BOK_FIXTURE_PROBE_OK`, `SIE_HTML_INDEX_BOUNDARY_OK`, and
  `KI10_SMOKE_OK`.
- `docker/ks-14/scripts/run-packaged-car-mcp-demo.sh` loaded the exact local
  `textus-semantic-integration-engine:0.2.0-SNAPSHOT` CAR and completed Help,
  Manual, OpenAPI, MCP, fixture, and provider-cleanup checks with
  `SIE_PACKAGED_CAR_ROUTES_OK` and `SIE_PACKAGED_CAR_MCP_OK`.
- `sbt --batch test cozyBuildCAR` passed 81 tests in 11 suites and rebuilt
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`. The artifact
  is 3,594,527 bytes with SHA-256
  `c5855e6182a67ce7dc8e7c1e018d835275738f55f30c1aa914fc147e11bd56f8`.
- Normal CAR lint passed without failures. The documented project-root
  `abi.manifest.missing` warning remains; the generated CAR descriptor contract
  passed.
- Lifecycle cleanup left no local CNCF listener, KS-14 CNCF container, smoke
  state file, local-demo directory, or packaged runtime bundle. Fuseki and the
  Chroma-compatible store remained reachable by design.
- This is closure-grade interim evidence, not final closure evidence. `P45-40`
  and `P45-41` remain open until the duration and stability gates close and the
  same validation is rerun after the final accepted smoke activity. Phase 5
  has not started.

## CNCF Execution-Clock Window Evidence

Evidence recorded on 2026-07-15 JST:

- CNCF `0.5.1-SNAPSHOT` introduced an advancing `Clock.offset` runtime clock,
  `textus.clock.virtual-start-at` configuration and CLI input, propagation into
  component `ExecutionContext`, and protected internal DSL access through
  `execution_clock`, `current_instant`, and `current_zoned_datetime`.
- CNCF executable specifications passed 57 focused tests across runtime-clock,
  runtime-config, execution-context, internal-DSL, and CLI-bootstrap suites.
  The snapshot was published only to local Ivy and Maven for this validation.
- `scripts/smoke/run-virtual-clock-window.sh` ran provider-backed actual-BoK
  probes for CNCF execution dates 2026-07-16, 2026-07-17, 2026-07-20,
  2026-07-21, 2026-07-22, and 2026-07-28 JST. All six runs passed actual BoK
  publication, SIE MCP projection, and CBD handoff checks.
- Each SIE and CBD log recorded `mode=offset`, the requested UTC-normalized
  virtual start, and a current time later than that start. The five consecutive
  execution business dates completed without a new P0 or P1 finding.
- The wall-clock runs occurred on 2026-07-15 JST and remain explicitly recorded
  in `target/smoke-virtual-clock/summary.tsv`; they are not represented as 14
  days of wall-clock elapsed operation.
- The first failed setup replaced the public dependency repository with local
  Maven and could not resolve transitive dependencies. A second runner attempt
  exposed asynchronous socket release between dates. Both runner/configuration
  defects were corrected before the accepted six-run window and are not product
  smoke failures.
- The accepted execution-calendar window spans 2026-07-15 through 2026-07-28
  inclusive. `P45-20` and `P45-33` are complete. Phase 5 has not started.
- After adding clock adoption to the existing-context runtime rebind path, nine
  focused CNCF specs passed, `0.5.1-SNAPSHOT` was republished locally, and a
  final provider-backed 2026-07-28 execution-date run passed with independent
  SIE and CBD clock audit lines. Its evidence is under
  `target/smoke-virtual-clock-final/`.

## Final Closure Evidence

Evidence recorded on 2026-07-15 JST after the accepted execution-clock window:

- `scripts/demo/run-local-mcp-demo.sh` passed with
  `SIE_BOK_FIXTURE_PROBE_OK` and `SIE_MCP_DEMO_OK`.
- `docker/ks-14/scripts/run-ki10-smoke.sh` passed with
  `SIE_BOK_FIXTURE_PROBE_OK`, `SIE_HTML_INDEX_BOUNDARY_OK`, and
  `KI10_SMOKE_OK`.
- `docker/ks-14/scripts/run-packaged-car-mcp-demo.sh` passed canonical Help,
  Manual, OpenAPI, MCP, provider cleanup, and fixture checks with
  `SIE_PACKAGED_CAR_ROUTES_OK` and `SIE_PACKAGED_CAR_MCP_OK`.
- `sbt --batch test cozyBuildCAR` passed 81 tests in 11 suites and built
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car`. The artifact
  is 3,594,722 bytes with SHA-256
  `25f09d49ea115e499584bd879d0513a415653f3c9fbb500321599dd0deb2d460`.
- Normal CAR lint had no failure. The known source-tree
  `abi.manifest.missing` warning remains assigned to Phase 5 Subphase 5.1, and
  the generated CAR descriptor contract passed.
- AI documentation review found no new semantic inconsistency in the CML,
  README workflows, or executed Help, Manual, OpenAPI, and MCP navigation.
- All Phase 4.5 checklist items are checked, no unresolved P0/P1 remains, and
  every open P2 has an owner and destination. Phase 4.5 is DONE. Phase 5 entry
  is accepted, but no Phase 5 implementation was performed.
