# Operational Smoke Report

Status: DONE

This document is the aggregate evidence ledger for Phase 4.5. Session details
use `smoke-session-template.md` or linked dated notes.

## Trial Window

- First accepted component-design session: 2026-07-15 JST
- Last accepted component-design session: 2026-07-15 JST
- Final accepted provider-backed CNCF execution date: 2026-07-28 JST
- CNCF execution-calendar span: 14 days inclusive
- Wall-clock run date span: 1 day, explicitly distinct from virtual execution
- Accepted sessions, including accepted-with-debt: 20 / 20 minimum
- Accepted-with-debt sessions: 20
- Failed sessions: 0
- Failed attempts retained in session history: 4
- P0/P1-free CNCF execution business days after the latest fix: 5 / 5

## Virtual Clock Verification

- CNCF `0.5.1-SNAPSHOT` accepts
  `--textus.clock.virtual-start-at=<ISO-8601-offset-date-time>` and injects an
  advancing offset clock into component `ExecutionContext`.
- Six provider-backed runs covered execution dates 2026-07-16, 2026-07-17,
  2026-07-20, 2026-07-21, 2026-07-22, and 2026-07-28 JST. Every run passed
  actual-BoK publication, SIE MCP projection, and CBD handoff probes.
- SIE and CBD logs independently recorded the requested UTC-normalized virtual
  start and a later current time. The audit summary is
  `target/smoke-virtual-clock/summary.tsv`.
- All runs occurred on wall-clock date 2026-07-15 JST. This report uses the
  virtual dates only as CNCF execution-calendar evidence and does not claim 14
  days of wall-clock elapsed operation.
- After runtime-rebind clock propagation was added, the republished CNCF
  snapshot passed one final 2026-07-28 provider-backed run. Its independent
  audit summary is `target/smoke-virtual-clock-final/summary.tsv`.

## Scenario Coverage

| Scenario | Accepted count | Required | Evidence |
| --- | ---: | ---: | --- |
| Terminology grounding | 16 | 3 | `P45-20260715-001` through `P45-20260715-009`, `P45-20260715-011` through `P45-20260715-017` |
| CAR discovery | 11 | 3 | `P45-20260715-001`, `P45-20260715-004`, `P45-20260715-005`, `P45-20260715-010` through `P45-20260715-012`, `P45-20260715-015`, `P45-20260715-017` through `P45-20260715-020` |
| SAR discovery | 5 | 3 | `P45-20260715-001`, `P45-20260715-004`, `P45-20260715-005`, `P45-20260715-010`, `P45-20260715-018` |
| Ambiguity | 3 | 3 | `P45-20260715-006` through `P45-20260715-008` |
| No-match | 6 | 3 | `P45-20260715-002`, `P45-20260715-004`, `P45-20260715-005`, `P45-20260715-012`, `P45-20260715-016`, `P45-20260715-018` |
| SIE-to-CBD detail handoff | 7 | representative | `P45-20260715-001`, `P45-20260715-010` through `P45-20260715-012`, `P45-20260715-018` through `P45-20260715-020` |
| Provider degradation/recovery | 1 | 1 | `P45-20260715-003` |
| BoK refresh/replacement | 1 | 1 | `P45-20260715-004` |
| Explicit HtmlIndexer boundary | 1 | 1 | `P45-20260715-005` |
| In-memory diagnostic isolation | 1 | 1 | `P45-20260715-006` |

## Quality Summary

- Tool-selection observations: directed setup probes selected all seven SIE
  tools and the CBD `getUsage` tool successfully; these are not accepted design
  sessions.
- Knowledge/evidence quality: SIE retained CAR/SAR existence-only evidence;
  CBD returned four usage references for the selected CAR.
- Ranking and response-size observations: exact SIE matches remained distinct
  from CBD's low-score deterministic operation inferences; the final report
  retained all evidence and uncertainty without exposing raw provider payloads.
- Candidate and identity observations: semantic search for unknown names can
  return related candidates. Exact explain or exact component lookup is the
  authoritative existence check and returned explicit no-match in session
  `P45-20260715-002`.
- Degraded-evidence observations: session `P45-20260715-003` retained Vector
  candidates while Fuseki was unavailable, withheld graph-backed claims, and
  restored exact RDF evidence after provider recovery.
- Refresh observations: session `P45-20260715-004` replaced one source-owned
  exact term, removed the stale exact identity, and retained one distinct CAR
  and SAR record across repeated publication.
- Ingestion-boundary observations: session `P45-20260715-005` observed zero
  rendered-page fetches during metadata-only ingestion, then indexed exactly
  one page through the explicit private HtmlIndexer operation. Public MCP
  exposed neither administration nor HtmlIndexer.
- Ambiguity observations: session `P45-20260715-006` retained two equal exact
  Platform identities as `ambiguous` in both search and exact explanation.
  Codex required explicit identity selection and did not treat controlled
  diagnostic evidence as actual BoK authority.
- Ranking observations: session `P45-20260715-007` added semantic context to a
  separate runtime-deployment design decision. The two Platform identities
  remained tied semantically and exactly, so Codex rejected ranking as an
  identity-selection mechanism. Both ambiguity sessions use the same
  controlled identity pair and therefore do not add data diversity.
- Context observations: session `P45-20260715-008` compared both candidate
  entity contexts. Their relationships described only document chunks and
  supplied no architectural ownership evidence, so similarity asymmetry did
  not resolve the ambiguity. The three ambiguity sessions satisfy the workflow
  observation threshold but use one controlled identity pair.
- Evidence-authority observations: session `P45-20260715-009` grounded
  Embedding and RDF exactly through provider-backed actual BoK metadata. Codex
  used semantic similarity for candidate discovery but required curated BoK or
  a provenance-bearing RDF relationship before accepting an architecture
  claim.
- Exact-handoff recovery: the initial `P45-20260715-010` attempt proved that
  exact lookup could not distinguish same-name, same-version CAR and SAR
  records. After `SMOKE-006`, the verification rerun preserved both kinds,
  retained SIE SAR existence when CBD SAR detail was absent, and accepted
  direct CAR reuse without inferring SAR composition.
- Explainable-retrieval observations: session `P45-20260715-011` grounded RDF
  and Embedding exactly, assigned Embedding to candidate discovery and RDF to
  relationship and evidence explanation, and reused the exact CAR interface
  for ingestion, search, and evaluation. Codex did not infer that those
  operations already implement the complete explainable retrieval flow.
- Dependency-boundary observations: session `P45-20260715-012` kept the
  semantic `nict-knowledgehub` candidate separate from exact no-match for the
  requested `embedding-provider` identity. It rejected a dedicated provider
  dependency while retaining the candidate's exact broader CAR identity.
- Tool-selection observations: session 012 omitted the requested
  `explainTerm` call after exact term search. The exact search response already
  supplied the canonical definition and evidence used by the decision, so the
  accepted result lost no grounding. Recurrence remains under observation.
- Provenance-display observations: session `P45-20260715-013` found curated
  prose describing complementary RDF and Embedding roles but no structured
  term-to-term relationship. Codex rejected a direct UI graph edge and kept
  exact term evidence, co-retrieval, and generated provenance visibly separate.
- Context-budget observations: session `P45-20260715-014` found one exact
  `searchTerms` result sufficient for normal canonical grounding and reserved
  `explainTerm` for ambiguity or explicit confirmation. Both query variants
  returned three chunks from one term without improving identity grounding;
  the enriched frame added retrieval evidence and provenance at greater
  observable response breadth.
- Review-gate observations: session `P45-20260715-015` used all seven public
  SIE operations to design an evidence-backed RDF / Embedding role-inversion
  gate. Codex kept semantic term and capability matches as candidates, required
  exact term grounding for review authority, and retained
  `nict-knowledgehub:car@0.1.0-smoke` as an unverified reuse candidate because
  SIE exposed existence but no capability or usage contract.
- Localization observations: session `P45-20260715-016` proved that English
  `Embedding` and registered Japanese reading `エンベディング` independently
  resolve to the same exact identity. Unregistered `意味ベクトル` and
  `アールディーエフ` remained no-match. The former's semantic candidates
  ranked RDF above Embedding, so Codex rejected score-based translation and
  kept original-input, candidate, and canonical caches separate.
- Cache-authority observations: session `P45-20260715-017` compared exact and
  compact term and CAR existence responses with full runtime status. Identity,
  source namespace, and evidence URI were observable, but no record revision,
  generation, ETag, digest, update timestamp, or refresh guarantee was exposed.
  Codex limited caching to session-local optimization or labeled historical
  evidence and required live exact revalidation before authoritative use.
- SAR boundary observations: session `P45-20260715-018` confirmed the exact SAR
  existence record through SIE and preserved exact CBD component and usage
  `no-match`. The same-name CAR was independently confirmed and inspected, so
  Codex justified a CAR dependency without substituting it for a deployable SAR
  composition or inferring unavailable SAR properties.
- Dependency-lock observations: session `P45-20260715-019` used SIE only for
  exact CAR discovery/provenance and CBD for catalog-declared artifact, SHA-256,
  operation, usage, publication, and freshness evidence. The advisory lock kept
  identity and artifact coordinates while forbidding unobserved byte integrity,
  ABI, compatibility, implementation, deployment, current-freshness, and
  generation claims.
- Source-aware admission observations: session `P45-20260715-020` separated CBD
  aggregate degradation from exact-source evidence. Broad requirement search
  returned four other CAR candidates, absent `selectedObservation`, no explicit
  conflict, and no `nict-knowledgehub`. Exact SIE/CBD routes separately matched
  that CAR, so Codex allowed candidate presentation and an advisory dependency
  while denying compatibility/deployability.
- Tool-selection observations: the initial session 020 attempt mislabeled a
  search score as exact confirmation and omitted `getComponentReference`. It
  was not accepted until a single exact verification call matched. A second
  verification explicitly established the broad search's absent hidden winner.
- Information gaps: the actual BoK `nict-knowledgehub` smoke CAR metadata has
  no ABI manifest, and its recorded `component_descriptor` has no version; the
  catalog path version remains observable. The current SIE-generated CAR
  descriptor has a version and is a separate artifact.
- SIE/CBD ownership observations: the Codex handoff used only the SIE response
  identity and the CBD public MCP operation, without reading SIE storage.
- Ledger audit: all twenty accepted sessions used suitable read-only retrieval
  tools without administration operations, retained evidence and uncertainty,
  and have complete debt records. Sessions 001, 010 through 012, and 018 through
  020 track their observed `SMOKE-005`; missing ABI/schema information remains
  explicit design uncertainty rather than an unowned smoke finding.

## Operational Summary

- Provider availability and recovery: session `P45-20260715-003` kept one SIE
  process responsive while Fuseki changed from ready to unavailable and back
  to ready; Chroma remained ready throughout.
- Latency observations: session `P45-20260715-001` completed five MCP calls and
  its design report in approximately 57 seconds; session
  `P45-20260715-002` completed eight MCP calls and its report in approximately
  161 seconds with high model reasoning effort; session
  `P45-20260715-003` completed twelve MCP calls and provider transitions in
  approximately 220 seconds across three low-reasoning Codex runs; session
  `P45-20260715-004` completed nine MCP calls and repeated source replacement in
  approximately 130 seconds across two low-reasoning Codex runs; session
  `P45-20260715-005` completed ten MCP calls, the direct HtmlIndexer boundary
  probe, and final trial checks in approximately 80 seconds across two
  low-reasoning Codex runs; session `P45-20260715-006` completed three MCP calls
  in approximately 30 seconds after in-memory runtime preparation; session
  `P45-20260715-007` completed four MCP calls in approximately 25 seconds after
  in-memory runtime preparation; session `P45-20260715-008` completed six MCP
  calls in approximately 55 seconds after in-memory runtime preparation;
  session `P45-20260715-009` completed four provider-backed MCP calls in
  approximately 75 seconds after runtime preparation. The initial
  `P45-20260715-010` attempt used fifteen read-only calls and approximately 100
  seconds before exposing the kind-qualified lookup defect; its verification
  rerun completed five SIE and five CBD Support calls successfully. Session
  `P45-20260715-011` completed seven SIE and three CBD Support calls in
  approximately 100 seconds after runtime preparation. Session
  `P45-20260715-012` completed five SIE and three CBD Support calls in
  approximately 90 seconds after runtime preparation. Session
  `P45-20260715-013` completed six SIE calls in approximately 100 seconds after
  runtime preparation. Session `P45-20260715-014` completed five SIE calls in
  approximately 70 seconds after runtime preparation. Session
  `P45-20260715-015` completed nine SIE calls in approximately 100 seconds after
  runtime preparation. Session `P45-20260715-016` completed eight SIE calls in
  approximately 75 seconds after runtime preparation. Session
  `P45-20260715-017` completed five SIE calls in approximately 50 seconds after
  runtime preparation. Session `P45-20260715-018` completed five SIE and five
  CBD Support calls in approximately 55 seconds after runtime preparation.
  Session `P45-20260715-019` completed three SIE and four CBD Support calls in
  approximately 65 seconds after successful runtime preparation. Its first
  setup attempt timed out before MCP use while a separately owned CBD SAR
  verification occupied local build/runtime preparation; owned cleanup and one
  later setup retry succeeded.
  Session `P45-20260715-020` completed three SIE and six CBD Support calls in
  approximately 180 seconds across its initial and verification runs. The
  initial design attempt required exact-tool correction. One later no-call
  verification failed after premature cleanup; owned runtime restart and the
  final single-call verification succeeded.
- Refresh and dataset ownership: CAR and SAR sharing one name now retain
  distinct kind-qualified RDF and Vector identities. Repeated refresh under the
  same `knowledgehub` identity removed stale terms without duplicating either
  component kind.
- Configuration and cleanup: loopback ports, PID ledger, source locations,
  checks, and cleanup are documented in `trial-runbook.md`.
- Diagnostic isolation: session `P45-20260715-006` remained healthy with
  `in-memory-rdf` and `in-memory-vector` while external provider endpoint
  variables were deliberately unreachable. Its owned server and temporary
  runtime directory were removed afterward.
- Security or credential observations: the loopback setup requires no secret;
  non-interactive Codex approval is scoped to the two exact smoke servers.

## Findings

| ID | Severity | Summary | Owner | State | Disposition | Evidence |
| --- | --- | --- | --- | --- | --- | --- |
| `SMOKE-001` | P1 | Fuseki rejected actual BoK descriptions containing line breaks. | SIE | fixed | Phase 4.5 fix | SPARQL control-character spec and successful actual ingestion on 2026-07-15 |
| `SMOKE-002` | P1 | Same-name CAR/SAR profiles collided in RDF and Vector provider identities. | SIE | fixed | Phase 4.5 fix | Kind-qualified projection spec and successful two-component publication on 2026-07-15 |
| `SMOKE-003` | P2 | CNCF MCP projection omits `readOnlyHint`, so non-interactive Codex requires an exact-server approval override. | CNCF | open | Phase 5 `P5-22` | Codex cancellation without override, followed by the seven-call setup probe and sessions `P45-20260715-002` through `P45-20260715-020` with bounded approval on 2026-07-15 |
| `SMOKE-004` | P2 | CBD token matching does not match `nict knowledgehub` to `nict-knowledgehub`. | CBD Support | open | CBD Support backlog | Actual-catalog no-match with informal spelling; exact identity succeeds |
| `SMOKE-005` | P2 | SIE exposes the actual SAR existence record but the Cozy BoK output has no corresponding rich SAR machine index for CBD detail. | Cozy | open | Cozy BoK producer backlog; Phase 5 `P5-23` / `P5-24` consume it only after producer contract clarification | `P45-20260715-001`, `P45-20260715-010` through `P45-20260715-012`, `P45-20260715-018` through `P45-20260715-020` |
| `SMOKE-006` | P1 | Exact component-reference lookup had no kind discriminator and could not select a same-name, same-version SAR when a CAR was also present. | SIE | fixed | Phase 4.5 fix | Commit `1f212d2`, 32 focused tests, 80 full tests, CAR build, normal CAR lint, and the successful provider-backed `P45-20260715-010` rerun |
| `SMOKE-007` | P2 | Exact BoK term definitions included non-visible HTML head and JSON-LD Article metadata, adding null and empty fields to MCP grounding context. | SIE | fixed | Phase 4.5 fix | Commit `ce7e3cd`, nine focused tests, 81 full tests, CAR build, normal CAR lint, and the successful provider-backed `P45-20260715-014` verification rerun |
| `SMOKE-008` | P2 | Public exact term and component-reference responses expose identity and evidence but no source-generation or freshness validator for safe cross-session cache authority. | SIE | open | Phase 5 `P5-31` / `P5-35` reconciliation | `P45-20260715-017`, `P45-20260715-019`, and `P45-20260715-020`: exact term/CAR responses and full status exposed no durable revision, generation, ETag, digest, update timestamp, or refresh guarantee |

## Regression Evidence

- Focused checks: 21 provider, component projection, metadata, and retrieval
  tests passed on 2026-07-15.
- `SMOKE-006` focused checks: 32 runtime catalog, generated CNCF MCP, and legacy
  MCP projection tests passed with Cozy `0.3.0-SNAPSHOT` generation on
  2026-07-15.
- `SMOKE-007` focused checks: all 9 `BokTermRetrievalSpec` tests passed,
  including exact grounding, evidence-summary, and Vector-document exclusion of
  non-visible style and JSON-LD metadata, on 2026-07-15.
- `SMOKE-007` provider-backed rerun: ready Fuseki and Chroma providers returned
  the same exact `technology:embedding` visible-body definition through
  `searchTerms` and `explainTerm`; compact and enriched query responses also
  excluded JSON-LD, `headline`, `null`, and page-style metadata. Final actual
  BoK, CBD handoff, store, process, state-file, and port checks passed.
- Final local in-memory lifecycle: `SIE_BOK_FIXTURE_PROBE_OK` and
  `SIE_MCP_DEMO_OK` passed on 2026-07-15 after the latest accepted smoke fix.
- Final stores-only lifecycle: `SIE_BOK_FIXTURE_PROBE_OK`,
  `SIE_HTML_INDEX_BOUNDARY_OK`, and `KI10_SMOKE_OK` passed against reachable
  Fuseki and Chroma-compatible stores on 2026-07-15.
- Final packaged-CAR lifecycle: canonical Help, Manual, OpenAPI, MCP, shared
  fixture, and provider cleanup passed with `SIE_PACKAGED_CAR_ROUTES_OK` and
  `SIE_PACKAGED_CAR_MCP_OK` on 2026-07-15.
- Final `sbt --batch test cozyBuildCAR`: 81 tests in 11 suites passed and
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car` was rebuilt on
  2026-07-15. The CAR is 3,594,722 bytes with SHA-256
  `25f09d49ea115e499584bd879d0513a415653f3c9fbb500321599dd0deb2d460`.
- Normal CAR lint: passed without failures; the source-tree
  `abi.manifest.missing` warning remains and the generated CAR descriptor
  contract passed.
- AI documentation review found no new semantic inconsistency across the CML,
  README workflow, and packaged Help, Manual, OpenAPI, and MCP navigation.
- These three-mode, full-test, build, and lint results were recorded after the
  final accepted CNCF execution-clock window and are final Phase 4.5 closure
  evidence.

## Setup Verification

- Actual source: terms 2, CAR references 1, SAR references 1.
- Provider publication: terms and two component references complete.
- Direct probes: `SIE_ACTUAL_BOK_SMOKE_OK`,
  `CBD_ACTUAL_HANDOFF_SMOKE_OK`, and
  `SIE_OPERATIONAL_SMOKE_TRIAL_OK`.
- Cozy producer coverage: all 37 `CozyBokProjectSpec` tests passed.
- Codex SIE surface: all seven read-only operations completed; query, explain,
  term, and component calls returned matched results and status was healthy.
- Codex handoff: RDF term matched, CAR reference matched at
  `0.1.0-smoke`, CBD usage matched, and four evidence references were returned.
- Setup probes remain excluded from the count. Twenty real design sessions are
  recorded as `P45-20260715-001` through `P45-20260715-020`.
- Session 010 retains its initial failed attempt and counts once after its
  successful kind-qualified verification rerun.

## Phase 5 Input

- Confirmed Phase 5 priorities:
- Checklist changes required:
- Deferred backlog:
- Entry-gate decision: pending
