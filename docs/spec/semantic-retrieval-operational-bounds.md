# Semantic Retrieval Operational Bounds

## Status

This document defines the Phase 5 query-limit portion of `P5-35`. It does not
yet define chunking, provider capacity, rebuild, or production embedding
bounds, so `P5-35` remains open.

## Query Limit Contract

`SemanticRetrieval.query`, internal RDF query, and
`SemanticRetrieval.explain` resolve one effective provider-work limit before
calling either RDF DB or Vector DB SPI.

The policy has two values:

- `defaultLimit` is used when the operation request omits `limit`;
- `maximumLimit` caps every caller-supplied limit before provider work.

The built-in policy uses `defaultLimit=10` and `maximumLimit=100`. Operators
may configure a default from 0 through the configured maximum and a maximum
from 1 through 1000. A negative caller-supplied limit retains the existing
zero-result behavior. Invalid policy relationships fail before provider work.

The effective limit bounds the combined retrieval budget. Vector results use
the budget first for semantic query. RDF enrichment receives only the
remaining budget. Explanation uses RDF evidence first and gives the remaining
budget to Vector evidence. A source-filtered query does not use RDF enrichment.

## Configuration Ownership

Standalone runtime configuration uses:

- `textus.sie.retrieval.default-limit`;
- `textus.sie.retrieval.maximum-limit`.

The corresponding environment names are
`TEXTUS_SIE_RETRIEVAL_DEFAULT_LIMIT` and
`TEXTUS_SIE_RETRIEVAL_MAXIMUM_LIMIT`.

CAR/SAR ActionCall execution resolves the same keys from CNCF
`ExecutionContext` resolved parameters through the component internal config
DSL. Execution-context values are authoritative for that call. Missing values
use the fixed component defaults of 10 and 100 rather than standalone runtime
configuration. A present non-integer value fails before provider work. SIE
does not read JVM properties or process environment from an ActionCall.

The legacy `Mcp.callTool` query and explanation routes invoke the same runtime
methods with the same `ProviderInvocation`; they cannot bypass the limit
policy. Public CNCF MCP projection reaches the generated SemanticRetrieval
operations and therefore uses the same ActionCall policy.

## Observability

Execution-aware retrieval records the effective, already-bounded value as the
`limit` attribute of the `semantic-retrieval` CallTree span. The span does not
record the raw caller value or semantic input. Provider result counts remain
bounded by the effective limit.

## Executable Specification

`SemanticRetrievalPolicySpec` proves defaulting, maximum capping, negative
request compatibility, and invalid-policy rejection.

`SemanticIntegrationRuntimeSpec` proves standalone property binding and caps
aggregate in-memory provider results with a configured maximum.

`ComponentFactorySpec` injects resolved CNCF parameters into an explanation
ActionCall and proves that an oversized request is capped in the CallTree and
public result. It also proves that absent ActionCall configuration is
independent from standalone limits and that malformed values fail before
provider work.

`SemanticIntegrationRuntimeInvocationSpec` continues to prove that query, RDF
query, and explanation share the controlled provider invocation and expose
only allowlisted retrieval attributes.

## Remaining `P5-35` Boundary

`P5-35` closure still requires documented and executable bounds for:

- input document and chunk size, overlap, and chunk count;
- in-memory and external provider capacity behavior;
- rebuild concurrency, batch size, cancellation, and recovery;
- production embedding dimensions, request batch, timeout, and provider
  compatibility.
