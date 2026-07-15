# Provider Observability

## Status

This document defines the Phase 5 provider observability contract. Provider
HTTP execution and each admitted attempt are correlated with the caller-owned
CNCF CallTree. Semantic query and explanation correlate their RDF and Vector
outcomes in the same CallTree. SIE emits the corresponding safe structured
events through the caller-owned `ExecutionContext`. It records bounded provider
and retrieval metrics exclusively through CNCF `ComponentMetricsRegistry`,
which publishes entries through the `component` runtime-metric scope. This
completes `P5-34`.

## Ownership

SIE owns provider-specific observation labels and safe semantic attributes.
CNCF owns CallTree collection, attribute sanitization, diagnostic export,
structured logging, and metrics integration.

SIE records observations only through the `ExecutionContext` supplied by the
calling ActionCall. It must not create an independent observability context for
provider work or retries.

## Structured Event and Metric Contract

SIE emits `semantic.provider.completed` after each provider execution. Its
allowlisted attributes are component identity, provider identity, HTTP method,
outcome, admission, final circuit state, reachability, HTTP status, attempt
count, retry count, initial circuit state, and circuit revision. Each admitted
attempt contributes `semantic.provider.attempt`; the outer execution contributes
`semantic.provider.request`, `semantic.provider.retry` when a retry occurred,
`semantic.provider.circuit_rejection` when admission was rejected, and
`semantic.provider.availability` when reachability was observed.

SIE emits `semantic.retrieval.completed` after each execution-aware query, RDF
query, or explanation. Its allowlisted attributes are component identity,
operation, retrieval outcome, RDF and Vector outcomes, applicable source scope,
status, final semantic outcome, and aggregate/provider result counts. The same
fixed labels record `semantic.retrieval.request`; `outcome=partial` and
`outcome=unavailable` are retained as bounded metric series.

Every metric declaration fixes its name, permitted labels, a maximum of 128
series, and the `component=textus-semantic-integration-engine` identity label.
Provider and retrieval durations use `ExecutionContext.clock`, never a system
clock. The event and metric helpers select only the listed attributes; they do
not accept URLs, text payloads, headers, identifiers, exceptions, or provider
diagnostics.

## CallTree Contract

Each execution-aware Fuseki or Chroma HTTP call emits one `provider-http` span.
Every admitted transport attempt emits one nested `provider-http-attempt` span.
An open-circuit rejection emits the provider span with `admission=rejected` and
no attempt span.

The provider span may carry only these fields:

- `calltree_kind`, fixed to `provider-http`;
- `provider`, limited to the configured provider identity;
- `method`, limited to the HTTP method label;
- `timeout_ms` and `max_attempts`;
- `attempt_count`, `retry_count`, and `admission`;
- circuit state, transition, and monotonic revision;
- semantic `outcome`, provider reachability outcome, and HTTP status.

The attempt span may carry only provider identity, HTTP method, attempt number,
timeout, semantic outcome, HTTP status, and transient/permanent disposition.
CallTree records the same caller-owned execution context across all retries.

## Retrieval CallTree Contract

Execution-aware `query`, RDF query, and `explain` calls emit one
`semantic-retrieval` span around all provider calls. The span carries only:

- `operation`, limited to `query`, `query-rdf`, or `explain`;
- the effective bounded result limit and fixed RDF/Vector
  provider identities;
- `source_scope`, limited to `all` or `filtered`, for semantic query;
- complete, partial, or unavailable retrieval outcome;
- success, failure, or skipped outcome and result count for each provider;
- aggregate result count, final semantic outcome, and status code.

A provider failure with a successful result from the other provider is
`partial`. Failure of every applicable provider is `unavailable`. A provider
which is intentionally bypassed because the source scope or result limit makes
it unnecessary is `skipped`, not failed.

## Sensitive-Data Boundary

Provider observation attributes must not contain:

- endpoint URL, origin path, query, fragment, or user information;
- request body, response body, RDF, document, chunk, or query text;
- source identity, entity type, entity identity, or other semantic key;
- request or response headers;
- authentication scheme metadata, credential reference, or credential value;
- exception text or provider diagnostic text that can carry submitted data.

This allowlist applies before CNCF CallTree sanitization. CNCF redaction remains
defense in depth and is not authorization to add unrestricted provider data.

## Executable Specification

`ProviderHttpExecutorSpec` enables the CNCF framework CallTree and proves:

- a transient response and successful retry produce two correlated attempt
  spans with one retry count;
- a permanent response does not retry;
- an open circuit rejects work without an attempt and a later half-open probe
  records its transition to closed;
- URL path/query data, response body, and authorization-header values do not
  appear in the rendered CallTree, structured event, or metric labels;
- retry attempt, retry, latency, provider availability, and circuit-rejection
  metrics use the corresponding fixed labels.

`SemanticIntegrationRuntimeInvocationSpec` proves:

- semantic query contains the nested Fuseki and Chroma provider spans;
- one provider failure and one provider success produce a successful partial
  retrieval observation;
- complete, partial, and unavailable outcomes retain the applicable provider
  outcomes and observed counts;
- query text, source identity, entity type, entity identity, and provider
  response content do not appear in the rendered CallTree or structured event;
- the partial retrieval metric carries only complete/partial/unavailable and
  provider outcome labels.

## Completion Boundary

`ComponentMetricsRegistry` is the only generic metric path permitted for those
SIE metrics. Each SIE declaration must fix its metric name, allowed labels, and
bounded series limit, and must include the fixed `component` identity label.
Labels outside that declaration are rejected before they reach the runtime
dashboard or OpenTelemetry exporter. The provider and retrieval specs exercise
the CallTree, structured-event, and metric-label exports with representative
sensitive inputs, closing `P5-34`.
