# Operational Smoke Report

Status: OPEN

This document is the aggregate evidence ledger for Phase 4.5. Session details
use `smoke-session-template.md` or linked dated notes.

## Trial Window

- First accepted session:
- Last accepted session:
- Calendar-day span:
- Accepted sessions: 0 / 20 minimum
- Accepted-with-debt sessions:
- Failed sessions:

## Scenario Coverage

| Scenario | Accepted count | Required | Evidence |
| --- | ---: | ---: | --- |
| Terminology grounding | 0 | 3 | |
| CAR discovery | 0 | 3 | |
| SAR discovery | 0 | 3 | |
| Ambiguity | 0 | 3 | |
| No-match | 0 | 3 | |
| SIE-to-CBD detail handoff | 0 | representative | |
| Provider degradation/recovery | 0 | 1 | |
| BoK refresh/replacement | 0 | 1 | |
| Explicit HtmlIndexer boundary | 0 | 1 | |

## Quality Summary

- Tool-selection observations: directed setup probes selected all seven SIE
  tools and the CBD `getUsage` tool successfully; these are not accepted design
  sessions.
- Knowledge/evidence quality: SIE retained CAR/SAR existence-only evidence;
  CBD returned four usage references for the selected CAR.
- Ranking and response-size observations:
- Information gaps: the local smoke CAR has no ABI manifest and its component
  descriptor has no version; the catalog path version remains observable.
- SIE/CBD ownership observations: the Codex handoff used only the SIE response
  identity and the CBD public MCP operation, without reading SIE storage.

## Operational Summary

- Provider availability and recovery: normal Fuseki/Chroma-backed publication
  is complete; the required degradation/recovery exercise remains open.
- Latency observations:
- Refresh and dataset ownership: CAR and SAR sharing one name now retain
  distinct kind-qualified RDF and Vector identities.
- Configuration and cleanup: loopback ports, PID ledger, source locations,
  checks, and cleanup are documented in `trial-runbook.md`.
- Security or credential observations: the loopback setup requires no secret;
  non-interactive Codex approval is scoped to the two exact smoke servers.

## Findings

| ID | Severity | Summary | Owner | State | Disposition | Evidence |
| --- | --- | --- | --- | --- | --- | --- |
| `SMOKE-001` | P1 | Fuseki rejected actual BoK descriptions containing line breaks. | SIE | fixed | Phase 4.5 fix | SPARQL control-character spec and successful actual ingestion on 2026-07-15 |
| `SMOKE-002` | P1 | Same-name CAR/SAR profiles collided in RDF and Vector provider identities. | SIE | fixed | Phase 4.5 fix | Kind-qualified projection spec and successful two-component publication on 2026-07-15 |
| `SMOKE-003` | P2 | CNCF MCP projection omits `readOnlyHint`, so non-interactive Codex requires an exact-server approval override. | CNCF | open | Phase 5 `P5-22` | Codex cancellation without override and seven successful calls with bounded approval on 2026-07-15 |
| `SMOKE-004` | P2 | CBD token matching does not match `nict knowledgehub` to `nict-knowledgehub`. | CBD Support | open | CBD Support backlog | Actual-catalog no-match with informal spelling; exact identity succeeds |

## Regression Evidence

- Focused checks: 21 provider, component projection, metadata, and retrieval
  tests passed on 2026-07-15.
- Local in-memory lifecycle:
- Stores-only lifecycle:
- Packaged-CAR lifecycle:
- `sbt test cozyBuildCAR`: 79 tests passed and
  `target/textus-semantic-integration-engine-0.2.0-SNAPSHOT.car` was built on
  2026-07-15.
- Normal CAR lint:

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
- Accepted design-session count remains zero because setup probes do not meet
  the real design-task criterion.

## Phase 5 Input

- Confirmed Phase 5 priorities:
- Checklist changes required:
- Deferred backlog:
- Entry-gate decision: pending
