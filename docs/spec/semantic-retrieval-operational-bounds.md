# Semantic Retrieval Operational Bounds

## Status

This document defines the Phase 5 query-limit, chunk-size/overlap, and
per-document, aggregate provider-capacity, and rebuild batch/admission portions
of `P5-35`. It also defines rebuild job observation, cooperative cancellation,
and retry recovery. Production embedding bounds remain undefined, so `P5-35`
remains open.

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

## Aggregate Provider Capacity

`SemanticProviderCapacityPolicy` bounds the projected document and chunk state
of each source-owned dataset and of the complete Vector DB provider. The
built-in policy uses:

- maximum 10,000 documents and 100,000 chunks per dataset;
- maximum 100,000 documents and 1,000,000 chunks per provider;
- absolute configurable maximum 1,000,000 documents and 10,000,000 chunks per
  dataset;
- absolute configurable maximum 10,000,000 documents and 100,000,000 chunks
  per provider.

Every maximum must be positive. A dataset maximum must not exceed its matching
provider maximum. Standalone runtime configuration uses:

- `textus.sie.indexing.maximum-documents-per-dataset`;
- `textus.sie.indexing.maximum-chunks-per-dataset`;
- `textus.sie.indexing.maximum-provider-documents`;
- `textus.sie.indexing.maximum-provider-chunks`.

CAR/SAR ActionCalls resolve the same keys through CNCF parameters and use fixed
component defaults when absent. Indexing, complete dataset replacement, and
rebuild all pass the resolved policy through the Vector DB SPI. A provider
which does not implement this bounded mutation contract fails closed instead
of silently accepting unbounded aggregate state.

The in-memory provider tracks successfully indexed documents and source-owned
datasets. Before a mutation, it computes the complete projected provider state
and validates both the affected dataset and provider totals. An invalid index,
dataset replacement, or rebuild leaves all existing documents and chunks
unchanged. Source registration alone does not count as an indexed document.

The Chroma provider sends all four effective maxima with index, dataset
replacement, and rebuild requests. The endpoint must validate its projected
state before mutation. When the endpoint returns `providerDocumentCount` and
`providerChunkCount`, SIE validates them against the requested provider maxima.
The fields remain optional for protocol compatibility; a response-side
violation is observable but cannot undo a remote mutation that ignored the
request contract.

## Rebuild Submission Execution

`SemanticRebuildExecutionPolicy` bounds one rebuild submission with:

- default batch size 500 and absolute configurable maximum 10,000;
- default maximum one concurrent submit and absolute configurable maximum 16.

Both values must be positive. Standalone runtime configuration uses:

- `textus.sie.rebuild.batch-size`;
- `textus.sie.rebuild.maximum-concurrent-jobs`.

CAR/SAR ActionCalls resolve the same keys through CNCF parameters and use fixed
component defaults when absent. Runtime rebuild resolves this policy together
with chunking, per-document capacity, and aggregate provider capacity before
calling the Vector DB SPI. A provider which does not implement the complete
bounded rebuild overload fails closed.

The in-memory provider admits no more than the configured number of concurrent
rebuild calls. Excess submissions return `status=busy` with zero processed
records without entering rebuild work. Admission is released in a `finally`
boundary after success or failure, so subsequent work can recover. Source and
dataset document traversal uses the configured batch size; state replacement
remains atomic after all batches validate.

The Chroma provider applies the same local concurrent-submit gate around HTTP
submission and sends `batchSize` and `maximumConcurrentJobs` to the provider.
Because a successful Chroma response may represent an asynchronous accepted
job, the endpoint remains responsible for enforcing the maximum across active
remote jobs after submission returns.

## Rebuild Job Lifecycle

The provider-neutral CML surface adds three SemanticRetrieval operations:

- `getRebuildStatus` observes one job without mutation;
- `cancelRebuild` requests cooperative cancellation;
- `retryRebuild` starts a distinct attempt from the recorded source, chunking,
  per-document capacity, aggregate capacity, and rebuild execution policy.

The query uses `RebuildJobStatusRequest`; cancellation and retry use distinct
`CancelRebuildRequest` and `RetryRebuildRequest` command values. This preserves
Cozy's QUERY/COMMAND input categories and generated request wrapper identities.
All three return the existing `JobResultResponse`. They remain administration
operations and are not added to SIE's MCP-ready allowlist.

Known lifecycle states include `running`, `cancelling`, `cancelled`, `rebuilt`,
`busy`, `active`, `not-found`, `unsupported`, and `unavailable`, in addition to
provider-returned asynchronous states such as `accepted`. Retry rejects an
active original job and returns a new job identity for an admitted terminal
job. Unknown providers fail closed with `unsupported`.

The in-memory provider records job requests and latest results for the lifetime
of that provider instance. It checks an atomic cancellation token between
source and dataset-document batches and never publishes partially rebuilt
state. Its ordinary rebuild call is synchronous and usually returns the
terminal result; cooperative cancellation is meaningful when another internal
caller already knows and manages the active job identity. A cancelled job can
be retried from its in-memory request record. This development provider does
not claim durable job history across process restart.

Chroma delegates durable asynchronous state to provider endpoints under the
collection boundary:

- `POST rebuild/status`;
- `POST rebuild/cancel`;
- `POST rebuild/retry`.

Each request carries `jobId`. Retry must return the new attempt identity. These
calls use the same CNCF-controlled provider invocation, authentication,
timeout, retry, circuit, and diagnostic path as rebuild submission. The remote
endpoint reports an unknown job as a successful JSON `JobResultResponse` with
`status=not-found`; a transport-level HTTP failure remains `unavailable`.

## Production Embedding Contract

SIE does not execute an OpenAI or OSS embedding client. The selected Vector DB
provider adapter owns model invocation and must implement the bounded protocol
`textus.sie.embedding.v1`. `SemanticEmbeddingPolicy` resolves:

- model identity, non-empty, free of control characters, and at most 256
  characters;
- dimensions, default 128 and absolute maximum 65,536;
- request batch size, default 128 and absolute maximum 2,048;
- embedding timeout, default 30 seconds and absolute maximum 300 seconds.

Standalone runtime configuration uses:

- `textus.sie.embedding.protocol-version`;
- `textus.sie.embedding.model`;
- `textus.sie.embedding.dimensions`;
- `textus.sie.embedding.request-batch-size`;
- `textus.sie.embedding.timeout-seconds`.

CAR/SAR ActionCalls resolve the same keys from CNCF execution parameters and
use fixed component defaults when absent. Unsupported protocol versions,
invalid model identities, and values outside the absolute bounds fail before
provider work.

The Chroma-compatible adapter request carries the complete contract under an
`embedding` object for document indexing, complete dataset replacement,
semantic query, and rebuild. A compatible provider must match protocol, model,
and dimensions exactly and may impose lower batch and timeout maxima. It echoes
the accepted contract in its response. SIE rejects a missing or mismatched echo
without interpreting the provider payload, preventing one collection from
mixing incompatible vector dimensions or model spaces.

The adapter stores protocol, model, and dimensions as collection metadata and
validates them before heartbeat, query, indexing, replacement, or rebuild work.
An existing collection without this identity, or with a mismatched identity,
is incompatible and must be migrated or rebuilt explicitly. Heartbeat also
publishes the adapter's maximum request batch size and embedding timeout; SIE
marks a provider unavailable when those capabilities cannot admit the configured
embedding policy.

The embedding timeout is the adapter's downstream model-call budget. It is
separate from `textus.sie.provider.timeout-seconds`, which bounds each SIE-to-
adapter HTTP attempt. The KS-14 deterministic adapter performs no downstream
network call, but validates the timeout and uses request-sized batches. A
production adapter must apply both values to its actual model client.

The KS-14 request schema also carries the resolved chunking, per-document,
per-dataset, provider-capacity, rebuild batch, and rebuild concurrency limits.
It validates projected document and chunk counts and computes embeddings before
deleting current document or dataset records. This protects current data from
validation and embedding failures; it does not claim transactional rollback if
the final Chroma mutation itself fails.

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

`SemanticProviderCapacityPolicySpec` proves exact dataset/provider boundaries,
independent document/chunk rejection, nested-limit validation, and absolute
configuration maxima. `SemanticIntegrationRuntimeSpec` proves that projected
index, dataset replacement, and rebuild excess is rejected atomically by the
in-memory provider. `ComponentFactorySpec` proves CNCF ActionCall parameters
bound provider state. `SemanticProviderSpec` proves that Chroma receives all
four limits and rejects excessive provider-reported aggregate counts.

`SemanticRebuildExecutionPolicySpec` proves defaults, absolute bounds,
concurrent busy rejection, and admission recovery after completion.
`SemanticIntegrationRuntimeSpec` proves standalone property binding.
`ComponentFactorySpec` proves CNCF ActionCall values reach the Chroma request,
and `SemanticProviderSpec` proves direct provider transmission.

`SemanticRebuildJobLifecycleSpec` deterministically holds an in-memory batch,
proves running/cancelling/cancelled transitions without partial publication,
then proves retry with a distinct observable job identity and explicit
not-found results. `SemanticProviderSpec` proves the three Chroma lifecycle
endpoint contracts. `ComponentFactorySpec` proves all three operations are
generated from CML and remain outside MCP-ready publication.

`SemanticEmbeddingPolicySpec` proves the supported compatibility identity and
all absolute execution bounds. `SemanticIntegrationRuntimeSpec` proves
standalone binding and invalid configuration rejection. `ComponentFactorySpec`
proves CNCF ActionCall values reach the adapter request. `SemanticProviderSpec`
proves request projection, compatible response handling, and fail-closed model
mismatch, heartbeat capability rejection, and rebuild capacity projection. The
KS-14 Python contract specifications prove persistent collection identity,
pre-mutation capacity checks, and adapter-local execution maxima. These
executable contracts complete `P5-35`.
