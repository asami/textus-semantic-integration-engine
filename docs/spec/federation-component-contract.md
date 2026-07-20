# Federation Component Contract

## Status

This document defines the provider-neutral component contract used by knowledge
domain CARs such as `textus-bok`. The canonical executable API is generated from
the SIE CML; this specification defines the behavior that CML and runtime must
satisfy.

## Service Boundary

SIE provides a `KnowledgeFederation` component service for domain components.
It is separate from provider administration and from MCP publication.

The service provides:

| Operation | Type | Purpose |
|---|---|---|
| `replaceDataset` | COMMAND | Replace one complete source-owned generation across the applicable RDF and Vector stores |
| `removeDataset` | COMMAND | Remove one source-owned dataset from every applicable store |
| `inspectDataset` | QUERY | Report the provider-neutral ownership, generation, counts, and aggregate state |

Generic retrieval continues through `SemanticRetrieval.query`,
`SemanticRetrieval.explain`, rebuild lifecycle operations, and
`SemanticRetrieval.status`. Provider initialization commands remain under the
non-MCP administration service.

No `KnowledgeFederation` operation is MCP Ready. A caller must use the generated
component API through CNCF ActionCall execution; it must not invoke SIE runtime
classes directly.

## Replacement Input

`replaceDataset` accepts one complete generation with these logical fields:

| Field | Cardinality | Contract |
|---|---|---|
| `datasetId` | 1 | Stable non-empty logical ownership ID; identical for RDF and Vector projection |
| `sourceId` | 1 | Stable identity of the source interpreted by the domain component |
| `generation` | 1 | Opaque non-empty source generation token used for idempotence and observation |
| `documents` | 0..* | Provider-neutral textual records for indexing and retrieval |
| `assertions` | 0..* | Provider-neutral subject/predicate/object knowledge statements |
| `evidence` | 0..* | Attributable evidence referenced by documents or assertions |

A document carries a stable document ID, source ID, textual content, optional
title, URI, media type, and opaque metadata. An assertion carries a stable
assertion ID, subject, predicate, object value, optional object type, and zero
or more evidence references. Evidence carries a stable evidence ID, source URI,
optional source version, optional observed time, and optional freshness token.

Domain-specific types and match semantics do not cross this boundary. In
particular, the contract contains no BoK term category, CAR/SAR profile,
component reference, Fuseki graph, Chroma collection, embedding model, or
provider credential field.

Opaque metadata must be valid structured data in the CML-selected representation;
it must not be interpreted as a substitute for required identity, generation,
or evidence fields.

## Replacement Behavior

- Replacement is complete source replacement, not append.
- The same `datasetId`, `sourceId`, and `generation` with byte-equivalent logical
  input is idempotent.
- A reused generation with different logical input fails before provider
  mutation.
- Document, assertion, and evidence IDs are unique within one generation.
- Every referenced evidence ID exists in the same replacement input.
- Every document source ID equals the request source ID.
- Invalid identity, duplicate identity, broken evidence reference, or malformed
  structured metadata fails before provider mutation.
- SIE maps assertions to RDF provider records and documents to Vector provider
  records without exposing physical graph or collection identities.
- SIE attempts the applicable provider replacements under one logical dataset
  ID and reports each provider outcome. It does not claim atomic rollback across
  remote providers.
- The aggregate is `complete` only when every applicable provider confirms the
  requested dataset and generation. Partial success is `degraded` and can be
  retried with the same complete generation.
- A completed retry does not append duplicate records or create another logical
  generation.

Empty documents or empty assertions are valid when the domain source has only
one projection kind. Both empty is valid only as an explicit empty generation
that removes stale records while retaining source ownership.

## Removal Behavior

`removeDataset` identifies the dataset and source. Removal:

- is idempotent;
- attempts every applicable provider even when one removal fails;
- reports individual provider outcomes and an aggregate state;
- removes owned source material so rebuild cannot recreate the dataset;
- never removes another source's dataset.

A dataset/source ownership mismatch fails before provider mutation.

## Inspection Behavior

`inspectDataset` returns only provider-neutral state:

- dataset ID, source ID, and current generation when present;
- document, assertion, and evidence counts;
- aggregate state: `absent`, `complete`, `degraded`, or `unavailable`;
- bounded diagnostic detail suitable for an operator;
- provider-kind outcomes without endpoint, credential, graph, collection, or
  implementation-specific configuration.

An absent dataset is a successful `absent` result, not a transport failure.
Provider unavailability is represented in the result when observation can be
completed; invalid input and execution-boundary failures remain structured
`Consequence` failures.

## Retrieval and Evidence

Generic query and explain results preserve stable source and document identity,
score, opaque metadata, and attributable URI where available. RDF concepts and
Vector chunks remain separate result projections so a domain component can
interpret evidence without treating inferred similarity as a curated fact.

SIE does not convert a generic retrieval candidate into a domain-specific exact
match. `textus-bok`, for example, owns exact, candidate, ambiguous, conflict,
insufficient-evidence, and no-match classification.

Status combines RDF, Vector, and embedding readiness. One unavailable provider
degrades the aggregate while operations that can still produce bounded results
remain available.

## Provider Isolation

The CML request and response graph must not contain:

- `RdfDbProvider`, `VectorDbProvider`, or provider implementation types;
- Fuseki endpoint, dataset, named-graph, or authentication configuration;
- Chroma endpoint, collection, model, embedding, or authentication
  configuration;
- retry, backoff, circuit-breaker, TLS, outbound-origin, or managed-container
  configuration.

Those values are resolved inside SIE from runtime configuration and CNCF
execution context according to the established provider specifications.

## Execution Context

Operation identity, time, resources, cancellation, logging, and correlation are
obtained through the CNCF ActionCall execution context and internal DSL. Domain
components and SIE implementations must not read process time, environment,
filesystem, network, random sources, or provider clients directly when the CNCF
execution boundary provides the corresponding capability.

## Required Executable Evidence

- CML/ABI inspection proves the three `KnowledgeFederation` operations and
  provider-neutral request/response model, with all operations non-MCP.
- In-memory replacement proves validation-before-mutation, complete replacement,
  idempotent retry, stale removal, inspection, and no post-removal rebuild.
- A fail-once provider proves degraded replacement and successful complete
  retry without duplicates.
- A non-BoK fixture proves publication, query, explanation, rebuild, and status
  without loading BoK types.
- Provider-backed verification proves the same logical IDs and result states
  without exposing physical provider configuration through CML.
- Component-boundary verification proves a consumer uses generated ActionCalls
  and cannot import provider SPI as part of the public contract.
