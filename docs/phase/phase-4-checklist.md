# Phase 4 Checklist

This checklist is the authoritative state ledger for Phase 4: Development/Demo
Verification Surface.

State meanings:

- `[x]`: completed and supported by evidence.
- `[ ]`: open within Phase 4 scope.

No checklist item is removed after it is introduced. Consolidation must retain
the original identifier in the replacement item.

Closure condition:

- every item below is `[x]`;
- local in-memory, provider stores-only, and packaged-CAR full-stack evidence is
  recorded in `phase-4.md`;
- final `sbt test cozyBuildCAR` and normal CAR-lint evidence is recorded in
  `phase-4.md`.

## Planning and Verification Baseline

- [x] `P4-01` Phase 4 purpose, non-goals, subphases, steps, and closure basis
  are recorded in `phase-4.md`.
- [x] `P4-02` In-memory local, provider stores-only, and packaged-CAR
  full-stack modes have distinct responsibilities and prerequisites.
- [x] `P4-03` Development scripts obtain the CNCF runtime version from the
  `project.yaml`-backed project metadata contract and contain no stale local
  fallback version.
- [x] `P4-04` SIE CAR Web metadata contains no unrelated Notice scaffold
  configuration and exposes only SIE-owned behavior.
- [x] `P4-05` Cozy-owned scaffold causes found by `P4-03` or `P4-04` are fixed
  in Cozy with regression coverage; SIE-local causes are documented as local.

## Deterministic BoK Demo Fixture

- [x] `P4-10` One checked-in metadata-only BoK KnowledgeSource contains
  evidence-bearing ambiguous terms and one CAR and SAR existence record.
- [x] `P4-11` Component specs and operator demo scripts consume the same fixture
  and verify exact, candidate, ambiguity, and no-match behavior.

## Local MCP Demo

- [x] `P4-20` One command starts an in-memory local server, waits for readiness,
  runs the demo, cleans up, and emits `SIE_MCP_DEMO_OK` on success.
- [x] `P4-21` Demo BoK ingestion runs through a private generated CNCF
  administration command and no ingestion operation is exposed through MCP.
- [x] `P4-22` Live `/mcp` `tools/list` exposes exactly the seven Phase 3
  read-only operations and excludes administration, legacy facade, and CBD
  detail operations.
- [x] `P4-23` Live `/mcp` calls verify terminology grounding and CAR/SAR
  existence references with evidence and explicit no-match behavior.
- [x] `P4-24` The local demo uses configurable ports, produces machine-checkable
  output, avoids external network dependencies, and cleans temporary runtime
  state deterministically.

## Provider Integration Demo

- [x] `P4-30` KS-14 smoke verification calls typed public MCP operations and no
  longer depends on legacy `Mcp.callTool` discovery.
- [x] `P4-31` Stores-only mode verifies ready Fuseki and Chroma providers with
  the same BoK fixture and MCP probe used by local mode.
- [x] `P4-32` An unavailable external provider produces observable degraded
  status without terminating the complete SIE runtime.
- [x] `P4-33` Provider-mode metadata-only BoK ingestion does not invoke
  HtmlIndexer; HTML indexing remains an explicit administration command.

## CAR and Runtime Verification

- [x] `P4-40` Automated verification checks CAR descriptor, generated ABI
  manifest, `component/main.jar`, runtime compatibility, and classpath/version
  agreement with `project.yaml`.
- [x] `P4-41` Packaged-CAR full-stack mode resolves the CAR from the configured
  local warehouse and executes the shared MCP probe successfully.
- [x] `P4-42` Live packaged-CAR verification checks component help, manual,
  OpenAPI, and MCP routes through their canonical protocols.
- [x] `P4-43` The source ABI baseline warning is either resolved for Phase 4 or
  recorded with rationale and a concrete Phase 5 handoff.

## Documentation and Closure

- [ ] `P4-50` README provides an external-service-free first-success command
  and distinguishes all three verification modes.
- [ ] `P4-51` KS-14 documentation describes current typed MCP operations,
  prerequisites, expected outputs, and provider failure diagnostics.
- [ ] `P4-60` Shell syntax checks and focused fixture/MCP contract tests pass.
- [ ] `P4-61` Local in-memory, stores-only, and packaged-CAR full-stack
  workflows complete successfully with recorded evidence.
- [ ] `P4-62` Final `sbt test cozyBuildCAR` and normal CAR lint succeed, with
  command, date, test count, CAR path, and residual warnings recorded in
  `phase-4.md`.
