# Managed Service Provider Runtime

## Purpose

Textus SIE can use Fuseki and a Chroma-compatible vector service either as
deployment-owned external endpoints or as component-runtime-owned services.
The lifecycle boundary is CNCF's provider-neutral `ServiceContainerRuntime`;
SIE owns only provider selection and provider-specific service declarations.

## Ownership Selection

External ownership is the default and preserves the existing endpoint contract.
An external provider endpoint is consumed directly and does not inspect or
mutate a service-container runtime.

Runtime ownership is explicit per provider:

- `textus.sie.fuseki.service.mode=managed`
- `textus.sie.chroma.service.mode=managed`

Managed mode is effective only when the corresponding provider is selected by
`textus.sie.rdf-db=fuseki` or `textus.sie.vector-db=chroma`. It requires an
explicit provider image. SIE contributes logical service identity, component
runtime ownership, one provider port, HTTP readiness, named persistence,
create-or-reuse, and stop-on-runtime-shutdown policy. CNCF owns provider
instance identity, host-port publication, compatibility checks, and lifecycle
transitions.

## Operation Boundary

Provider-facing ActionCalls resolve managed endpoints through the observed
Subsystem service-container runtime before constructing the existing SIE
provider runtime. Resolution failure remains a structured `Consequence` and
prevents provider HTTP calls. Successfully resolved provider configurations are
cached by the component factory; CNCF's registry remains the authoritative
idempotence boundary.

Explicit endpoint arguments accepted by provider-administration operations are
external targets for that operation. They do not create or mutate managed
services.

## Provider Definitions

Fuseki uses logical service `textus-sie-fuseki`, container port `3030`, HTTP
readiness `/$/ping`, and a named data volume. The Chroma-compatible embedding
adapter uses logical service `textus-sie-vector`, container port `8081`, HTTP
readiness `/api/v1/heartbeat`, and a named data volume.

Image contents remain deployment artifacts. In particular, provider-specific
configuration files, authentication, embedding protocol/model policy, dataset
initialization, and seed import are not generic lifecycle properties.

## Compose Boundary

`docker/ks-14` remains development and heavy-validation tooling. CNCF does not
interpret its Compose files, environment variables, host mounts, dependency
graph, init containers, or build directives. The managed-service path and the
Compose path may use equivalent provider images, but they are independent
deployment mechanisms.
