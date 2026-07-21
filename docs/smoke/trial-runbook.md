# Operational Smoke Trial Runbook

## Scope

This runbook starts the provider-backed trial with a composed Textus BoK/SIE
SAR and a separate CBD Support MCP endpoint. It uses an actual Cozy-generated
BoK site, keeps BoK ingestion metadata-only by default, and records CAR/SAR
existence separately from CBD usage detail.

## Source Baseline

The initial local baseline is the generated KnowledgeHub site. Its
`cncf.knowledge-source.v1` manifest must contain:

- at least two glossary terms;
- one `cncf.component-reference-index.v1` CAR entry;
- one `cncf.component-reference-index.v1` SAR entry;
- relative evidence and catalog paths with no credential or local absolute path.

The current trial registers the existing `nict-knowledgehub` CAR and its
CAR-only deemed SAR under the explicit local development coordinate
`0.1.0-smoke`. This coordinate is trial data, not a public release. Cozy release
catalogs intentionally omit SNAPSHOT versions.

Generate the site with the current Cozy checkout:

```sh
cozy --runtime-dev-dir /Users/asami/src/dev2025/cozy \
  bok build /Users/asami/src/Project2026/bok-knowledgehub --strategy preview
```

## Start

No credential is required for the loopback trial. Export only source locations;
do not commit private catalog credentials or tokens.

```sh
export TEXTUS_SMOKE_BOK_ROOT=/Users/asami/src/Project2026/bok-knowledgehub/website.d
export TEXTUS_CBD_SUPPORT_ROOT=/Users/asami/src/dev2026/textus-cbd-support
export TEXTUS_BOK_ROOT=/Users/asami/src/dev2026/textus-bok
scripts/smoke/start-trial.sh
```

The owned endpoints are:

| Port | Owner | Route |
| ---: | --- | --- |
| 19531 | generated BoK HTTP source | `/metadata/cncf/knowledge-source.json` |
| 18005 | Textus BoK/SIE SAR | `/mcp` |
| 19534 | CBD Support | `/mcp` |

Fuseki remains on port 9030 and the Chroma-compatible adapter remains on port
8081. Runtime PIDs and logs are stored below `target/smoke-trial/`. The BoK
HTTP source, BoK/SIE SAR, and CBD server run as separately labeled user launchd
jobs so `check-trial.sh` can verify them after the starting shell exits.
Start-up refuses occupied ports and cleans only processes it started when
verification fails.
The trial generation token hashes relative metadata/RDF inputs together with
the BoK normalization contract, so provider replacement is idempotent for an
unchanged trial and advances when either source data or projection semantics
changes.

### Virtual Execution Window

CNCF `0.5.1-SNAPSHOT` or later can start an advancing offset clock at an
explicit instant. Set the value once and the trial launcher passes it to both
the BoK/SIE SAR and CBD Support:

```sh
export TEXTUS_SMOKE_VIRTUAL_START_AT=2026-07-28T09:00:00+09:00
scripts/smoke/start-trial.sh
```

The value must include `Z` or an explicit offset. Each runtime log must contain
`runtime clock mode=offset` with `current` and `virtual-start` values. The clock
continues to advance after startup; it is not fixed.

Use the window runner for multiple audited execution dates:

```sh
scripts/smoke/run-virtual-clock-window.sh \
  2026-07-16T09:00:00+09:00 \
  2026-07-17T09:00:00+09:00
```

Evidence is retained under `target/smoke-virtual-clock/`. The summary records
both the wall-clock run time and CNCF execution time. Virtual execution dates
must never be reported as unrecorded wall-clock elapsed time.

## Codex MCP Registration

Register the two knowledge roles separately:

```sh
codex mcp add textus-bok-smoke --url http://127.0.0.1:18005/mcp
codex mcp add textus-cbd-support-smoke --url http://127.0.0.1:19534/mcp
codex mcp list
```

The composed endpoint must expose exactly seven component read tools: three
generic SIE retrieval tools and four BoK-owned terminology/component-existence
tools. CNCF may additionally expose its `tool.*` platform tools. CBD Support
must expose the six component retrieval tools used by the handoff and may also
expose its six read-only CAR Review result tools. Administration, ingestion,
provider mutation, and HtmlIndexer operations must remain absent.

Codex currently receives no `readOnlyHint` annotation from CNCF. Interactive
sessions can approve these exact read-only tools when prompted. For a bounded
non-interactive smoke run, approve only the two named trial servers:

```sh
codex exec --ephemeral --sandbox read-only \
  -c 'mcp_servers.textus-bok-smoke.default_tools_approval_mode="approve"' \
  -c 'mcp_servers.textus-cbd-support-smoke.default_tools_approval_mode="approve"' \
  'Use Textus BoK to ground RDF and discover nict-knowledgehub, then use CBD Support to obtain its usage evidence.'
```

Do not use a global approval override for unrelated MCP servers. CNCF-owned
read-only tool annotations remain a tracked interoperability improvement.

The representative handoff is:

1. use Textus BoK to ground a BoK term;
2. use Textus BoK to discover the CAR/SAR identity and evidence;
3. pass the CAR identity, kind, and version to CBD Support;
4. use CBD Support to obtain catalog-backed operations and usage evidence.

Pass the exact identity returned by Textus BoK (`nict-knowledgehub`), rather than an
informal spelling such as `nict knowledgehub`, to the CBD detail operation.

## Check And Record

```sh
scripts/smoke/check-trial.sh
```

Create a dated note from `docs/smoke/smoke-session-template.md` for every real
component-design task. Record tool selection, response summary, evidence,
decision, latency, issue owner, and accepted/failed state. Do not count health
checks as design sessions.

## Stop

```sh
scripts/smoke/stop-trial.sh
codex mcp remove textus-bok-smoke
codex mcp remove textus-cbd-support-smoke
```

The stop script removes the owned BoK/SIE SAR, CBD, and local BoK HTTP processes. It
leaves Fuseki and the Chroma-compatible adapter running for reuse. Use the KS-14
Docker lifecycle separately when those shared stores should be stopped.

## Known Baseline Debt

The current dirty `nict-knowledgehub` development checkout cannot rebuild its
CAR because its legacy generated component descriptor omits the project version.
Phase 4.5 therefore uses the previously generated archive and records the
explicit `0.1.0-smoke` catalog coordinate. Repairing that separate project is
not required to test BoK metadata replacement, but it must not be mistaken for a
public release validation.
