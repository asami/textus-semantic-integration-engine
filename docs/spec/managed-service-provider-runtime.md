# Managed Service Provider Runtime Specification

## Configuration

The following provider-owned settings are supported:

| Provider | Settings |
| --- | --- |
| Fuseki | `textus.sie.fuseki.service.mode`, `.image`, `.volume-name`, `.startup-timeout-seconds` |
| Chroma-compatible vector service | `textus.sie.chroma.service.mode`, `.image`, `.volume-name`, `.startup-timeout-seconds` |

`mode` MUST be `external` or `managed` and defaults to `external`. Managed mode
MUST require a valid image. Startup timeout MUST be a positive integral number
of seconds. Invalid present settings MUST fail before provider construction.

## Resolution

- External mode MUST retain the configured endpoint and MUST NOT request the
  Subsystem service-container runtime.
- Managed mode MUST request the observed Subsystem runtime and resolve the
  corresponding runtime-owned definition before provider construction.
- Missing runtime installation, lifecycle failure, or readiness failure MUST
  remain a structured failure and MUST prevent provider HTTP execution.
- Repeated successful resolution MUST converge on one compatible runtime-owned
  service and one cached provider runtime.
- If both Fuseki and vector managed modes are selected, both MUST resolve before
  the combined provider runtime is made visible to an operation.

## Typed Definitions

The Fuseki definition MUST use service `textus-sie-fuseki`, owner
`component-runtime:textus-semantic-integration-engine`, container port `3030`
named `fuseki-api`, HTTP readiness `/$/ping`, one named volume,
`CreateOrReuse`, and `Stop`.

The vector definition MUST use service `textus-sie-vector`, the same owner,
container port `8081` named `vector-api`, HTTP readiness
`/api/v1/heartbeat`, one named volume, `CreateOrReuse`, and `Stop`.

Resolved credential-free endpoints MUST replace only the corresponding provider
endpoint fields in `SemanticRuntimeConfig`. Dataset, collection,
authentication, resilience, embedding, indexing, and retrieval policy MUST
remain unchanged.

## Excluded Behavior

Managed lifecycle MUST NOT interpret Compose, execute Docker commands, expose
arbitrary arguments or host mounts, initialize datasets, import seed content,
or move Fuseki/Chroma/embedding policy into CNCF core.

## Executable Evidence

`SemanticManagedServiceRuntimeSpec` provides daemon-free fake-gateway evidence
for external bypass, dual managed endpoint resolution, definition shape,
idempotent repeated resolution, and missing-runtime failure. Component factory
evidence verifies that provider-facing runtime resolution uses this boundary.
