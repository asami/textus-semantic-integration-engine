# Provider Resilience Policy

## Status

This document defines the Phase 5 provider resilience contract. The bounded
policy model, deterministic circuit state machine, strict runtime configuration
loading, provider-descriptor transport, deterministic classified execution
contract, execution-aware Fuseki/Chroma adapter paths, provider availability
transitions, and ActionCall delay binding are implemented. Public
SemanticRetrieval and legacy MCP ActionCalls construct the execution-aware
provider invocation. This completes `P5-30`.

## Ownership

SIE owns resilience policy for the Fuseki RDF DB and Chroma Vector DB provider
adapters. CNCF owns the `ExecutionContext`, runtime clock selection, internal
clock DSL, provider call execution, HTTP driver, and observability mechanisms.

SIE must not read `Clock.systemUTC()`, `Instant.now()`, or another ambient clock
for retry or circuit decisions. An ActionCall obtains time through
`current_instant` and passes that execution time to the provider boundary.

## Configuration Contract

The provider construction boundary validates the following common properties and
equivalent uppercase underscore environment names:

| Property | Minimum | Maximum | Default |
| --- | ---: | ---: | ---: |
| `textus.sie.provider.timeout-seconds` | 1 | 120 | 5 |
| `textus.sie.provider.max-retries` | 0 | 5 | 2 |
| `textus.sie.provider.initial-backoff-millis` | 1 | 60000 | 100 |
| `textus.sie.provider.max-backoff-millis` | initial backoff | 60000 | 1000 |
| `textus.sie.provider.circuit-failure-threshold` | 1 | 20 | 3 |
| `textus.sie.provider.circuit-open-millis` | 100 | 300000 | 30000 |

Invalid policy values fail provider construction. They must not be silently
clamped, converted to unbounded work, or replaced with defaults after a caller
explicitly supplied them.

`timeout-seconds` continues to control the existing per-attempt HTTP timeout.
The retry, backoff, and circuit properties are validated and retained in the
Fuseki/Chroma provider descriptors. The execution-aware ActionCall path uses
the validated policy for every provider attempt.

The existing descriptor/config `timeoutSeconds` field remains a source-
compatibility override. Provider construction normalizes that value into one
`effectiveResiliencePolicy`; HTTP and future resilience execution must consume
the effective policy rather than retaining two timeout sources.

## Retry And Backoff

- Timeout applies to each provider attempt, not to an unbounded operation.
- `max-retries` counts additional attempts after the initial attempt.
- Retry backoff doubles from `initial-backoff-millis` and is capped by
  `max-backoff-millis`.
- A retry occurs only for an explicitly classified transient transport or
  provider response. Invalid requests, authorization failures, parse failures,
  compatibility failures, and other permanent outcomes are not retried.
- The HTTP transient allowlist is `408`, `425`, `429`, `500`, `502`, `503`, and
  `504`. Other redirects, client failures, and server compatibility failures
  such as `501` and `505` are permanent unless a later explicit provider policy
  adds them.
- HTTP response classification produces structured semantic failures.
  `ProviderFailureDisposition.classify` reads the resulting semantic status; it
  does not parse exception or response text. Provider response bodies are not
  copied into failure messages.
- A permanent outcome proves that the provider transport answered, closes a
  half-open probe, and is returned unchanged. It does not increment the circuit
  availability-failure count.
- Backoff scheduling uses the CNCF execution clock and execution mechanism; a
  provider adapter must not call `Thread.sleep` directly.

`ProviderResilienceExecutor` receives current time and bounded delay through
`ProviderExecutionControl`. It applies the same configured timeout to every
attempt, schedules only policy-derived backoff values, and never reads ambient
time or sleeps directly. A failed delay stops the retry sequence and records one
terminal availability failure.

`ProviderHttpExecutor` is owned by one configured provider instance. It retains
that provider's circuit state and passes the caller's CNCF `ExecutionContext`
plus the policy timeout to every `SemanticHttp` attempt. It never constructs a
replacement execution context for a retry. Fuseki and Chroma must share neither
an executor nor circuit state.

`ProviderInvocation` is the SIE-internal SPI value that carries one caller-owned
`ProviderExecutionControl` and CNCF `ExecutionContext`. Existing public provider
methods remain source-compatible for standalone and in-memory use. The
execution-aware overloads are the required CAR runtime path: Fuseki and Chroma
route every GET/POST operation on that path through their own
`ProviderHttpExecutor`. In-memory providers accept the same internal contract
through the SPI defaults and do not introduce retry delay. Their rebuild
fallback identifier uses CNCF execution-context ID generation on the
execution-aware path and a provider-local monotonic sequence on the
source-compatible path.

Chroma rebuild fallback identifiers must not read ambient time. An
execution-aware rebuild delegates its fallback to the caller-owned CNCF ID
generation context; a legacy direct call uses a provider-local monotonic
sequence. Both paths remain collision-free without ambient time.

## Circuit Breaker

- Circuit state is owned by one configured provider instance.
- Closed state counts consecutive terminal provider-call failures. A successful
  call resets the count.
- Reaching `circuit-failure-threshold` opens the circuit until the caller's
  execution instant reaches the configured open deadline.
- An open circuit rejects calls without HTTP work.
- At the deadline, exactly one call becomes a half-open probe. Concurrent calls
  remain rejected until that probe records success or failure.
- A successful probe closes and resets the circuit. A failed probe starts a
  complete new open interval.

`ProviderCircuitBreaker` receives `Instant` explicitly. This makes offset and
manual CNCF clocks authoritative and allows deterministic tests without a
fixed production clock.

## Availability And Runtime Continuity

Every execution-aware provider call emits one circuit transition observation
with a monotonic revision. The provider-owned availability tracker ignores
older concurrent completion observations and derives current state as follows:

- a successful call from a closed circuit with no retained failure is `ready`;
- a terminal health failure below the circuit threshold is `degraded`;
- an open circuit, including a rejected health call, is `unavailable`;
- the first successful call after a failed or open state is retained as
  `recovered` until health observes it;
- the health observation after the retained `recovered` state is `ready`.

`recovered` is operational for aggregate readiness. Provider diagnostics name
the transition, current circuit state, consecutive failure count, and retry
instant when present. HTTP response bodies are not diagnostic content.
Recovery therefore remains observable even when a query, explanation, or
mutation performs the successful half-open probe before a status request.

Runtime aggregate status is `healthy` when RDF and Vector are both operational,
`degraded` when exactly one is operational, and `unavailable` when neither is
operational. Semantic query and explanation preserve runtime availability by
returning bounded partial results when either applicable provider succeeds.
They return service unavailable only when every applicable provider fails.

These transitions complete `P5-31`. They do not supply a knowledge-source
generation or freshness validator; that `SMOKE-008` contract remains under
`P5-35`.

## Completion Evidence

`ProviderExecutionControl.awaitDelay` delegates to CNCF's internal
`await_delay` DSL. The DSL rejects negative durations, records the capability
call, advances the active manual execution profile by the requested bounded
duration, and uses the CNCF realtime scheduler otherwise. SIE providers do not
call `Thread.sleep` or obtain an ambient clock.

Public SemanticRetrieval register, index, query, explain, rebuild, and status
ActionCalls, the provider administration Chroma ActionCalls, and the legacy
private MCP facade construct one `ProviderInvocation` from the CNCF internal
clock, configuration, and execution-context DSL and select the execution-aware
runtime overloads. Existing virtual-time provider contract specifications cover
Fuseki and Chroma retry/circuit behavior. `ComponentFactorySpec` adds the CAR
boundary evidence: an `initializeChroma` ActionCall receives `503` for its first
source registration, waits through the internal DSL, retries exactly once, and
successfully completes the source-owned replacement. This completes `P5-30`.
