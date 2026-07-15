# Semantic Retrieval Operational Bounds

## Status

This document defines the Phase 5 query-limit, chunk-size/overlap, and
per-document indexing-capacity portions of `P5-35`. It does not yet define
aggregate provider capacity, rebuild execution, or production embedding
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

## Chunking Parameter Contract

`SemanticRetrieval.indexDocument` and `SemanticRetrieval.rebuild` resolve one
chunk-size/overlap pair before calling the Vector DB SPI. The built-in policy
uses:

- default chunk size 800 characters and overlap 100 characters;
- configurable default maximum chunk size 8192 characters;
- configurable default maximum overlap 2048 characters;
- absolute maximum chunk size 32768 characters;
- absolute maximum overlap 8192 characters.

Chunk size must be at least 80 characters. Overlap must be non-negative, no
greater than its configured maximum, and strictly less than the effective
chunk size so chunking always makes forward progress. Explicit invalid values
are rejected rather than clamped.

Standalone runtime configuration uses:

- `textus.sie.chunking.default-size`;
- `textus.sie.chunking.default-overlap`;
- `textus.sie.chunking.maximum-size`;
- `textus.sie.chunking.maximum-overlap`.

CAR/SAR ActionCalls resolve the same keys through CNCF resolved parameters.
This includes `SemanticRetrieval.indexDocument`,
`SemanticRetrieval.rebuild`, `KnowledgeStoreAdmin.initializeChroma`, and
`KnowledgeStoreAdmin.rebuildChroma`. Missing values use the fixed built-in
policy rather than standalone runtime configuration. Present malformed or
inconsistent values fail before provider work. Chroma initialization also
validates the policy before source retrieval, so an invalid request performs
neither URL access nor provider mutation.

`indexDocument` has a declared `Consequence` failure channel and reports an
invalid request there. The existing rebuild ABI returns a job response rather
than `Consequence`; an invalid rebuild therefore returns
`jobId=semantic-index-not-started`, `status=invalid`, and
`processedCount=0`. No provider job or mutation starts in either case.

## Per-Document Indexing Capacity

`SemanticIndexingCapacityPolicy` bounds every source/document accepted through
the runtime and every document in a Vector dataset replacement. The built-in
policy uses:

- maximum document size 1,048,576 characters;
- maximum generated chunks per document 4,096;
- absolute configurable document maximum 16,777,216 characters;
- absolute configurable chunk-count maximum 65,536.

The configurable minima are 80 characters and one chunk. Standalone runtime
configuration uses:

- `textus.sie.indexing.maximum-document-characters`;
- `textus.sie.indexing.maximum-chunks-per-document`.

CAR/SAR ActionCalls resolve these keys through CNCF parameters and use fixed
component defaults when absent. Source registration validates document size.
Indexing validates document size and estimated chunk count after chunking is
resolved. The in-memory provider repeats this validation after resolving a
previously registered source, so omitting inline content does not bypass the
bound. Vector dataset replacement applies the same per-document checks before
mutating any provider.

The Chroma provider sends the effective chunking and per-document maxima to the
provider endpoint. The endpoint must enforce those request fields before
mutation. SIE also rejects a returned `chunkCount` above the requested maximum;
that response check detects a provider contract violation but cannot undo a
remote mutation that ignored the request.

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

`SemanticChunkingPolicySpec` proves valid default/explicit parameter
resolution, fixed absolute bounds, and the forward-progress invariant.

`SemanticIntegrationRuntimeSpec` proves standalone chunking configuration and
that invalid index/rebuild requests leave the Vector provider unchanged.

`ComponentFactorySpec` proves the ActionCall maximum rejects oversized index,
Chroma initialization, and Chroma rebuild requests. It proves invalid Chroma
initialization performs no source access or provider mutation, and that absent
ActionCall configuration remains independent from standalone chunking
defaults.

`SemanticIndexingCapacityPolicySpec` proves exact document/chunk-count
boundaries and configuration rejection. `SemanticIntegrationRuntimeSpec`
proves inline, registered-source, and Vector dataset replacement rejection
before in-memory mutation. `SemanticProviderSpec` proves Chroma receives both
limits and rejects an excessive provider-reported chunk count.

## Remaining `P5-35` Boundary

`P5-35` closure still requires documented and executable bounds for:

- aggregate in-memory and external provider document/chunk capacity;
- rebuild concurrency, batch size, cancellation, and recovery beyond the
  parameter validation defined above;
- production embedding dimensions, request batch, timeout, and provider
  compatibility.
