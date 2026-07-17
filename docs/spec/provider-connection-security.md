# Provider Connection Security

## Status

This document defines the Phase 5 provider connection security contract under
`P5-33`. Endpoint transport, outbound-origin enforcement, opaque credential
resolution, execution-aware authenticated header injection, and ActionCall
invocation are implemented. Non-secret operator authentication metadata is
validated and bound to both external provider descriptors. This completes the
defined `P5-33` contract.

## Endpoint Policy

- Provider endpoints are absolute `http` or `https` URIs with a host.
- Plain HTTP is accepted only for literal loopback hosts used by the local or
  sidecar provider workflow.
- Non-loopback providers require HTTPS.
- The configured Fuseki and Chroma endpoints are the single source of truth for
  the exact outbound origin set. No second operator-maintained allowlist can
  drift from those endpoints.
- Origin comparison lowercases scheme and host and removes default ports 80 and
  443. Paths do not participate in origin identity.
- Automatic HTTP redirect handling is disabled for SIE HTTP calls. A recognized
  redirect response remains observable and cannot silently move work to another
  origin.

The secure production shape is therefore explicit:

```text
textus.sie.fuseki.endpoint=https://fuseki.example/service
textus.sie.chroma.endpoint=https://chroma.example/service
```

KS-14 packaged-CAR verification is the narrow sidecar exception. Its Compose
override places CNCF, Fuseki, and the embedding adapter in one network
namespace and configures `127.0.0.1` provider endpoints through mounted CNCF
configuration. It does not admit Docker service names or other non-loopback
HTTP origins.

## Sensitive Data

- User information embedded in an endpoint URI is rejected. User names,
  passwords, bearer tokens, and API keys must not be encoded in provider URLs.
- Endpoint query and fragment data is rejected because those locations commonly
  leak tokens through logs, metrics, diagnostics, and proxy traces.
- Provider status exposes only the canonical origin, plus the non-sensitive
  dataset or collection identity. It does not expose the configured endpoint
  path.
- Structured HTTP failures expose status and canonical origin only. They do not
  include response bodies, URI user information, paths, queries, or fragments.
- Provider request headers are not added to `ProviderRequest` diagnostic
  properties or provider availability detail.

## Credential Boundary

SIE does not accept raw credentials in CML operations, CAR descriptors, endpoint
URIs, dataset names, or collection names. Production credentials must be named
by an opaque reference, resolved from the CNCF execution environment at the
provider call boundary, and converted to an outbound authentication header only
for the selected provider origin.

- Credential references use
  `config-key/textus.sie.provider-secret.<provider>` and never carry the
  credential value. The fixed secret namespace also makes CNCF diagnostic
  redaction independent of an operator-chosen key name.
- Bearer, Basic, and API-key schemes map to `Authorization: Bearer`,
  `Authorization: Basic`, and `X-Api-Key` respectively.
- SIE delegates resolution to `ProviderExecutionControl`; it does not read CNCF
  resolved parameters, ambient JVM properties, or environment variables. The
  ActionCall binding constructs this control through CNCF internal DSL.
- Resolution happens after exact-origin authorization and immediately before
  each provider transport attempt, including retries. Direct compatibility calls
  with authentication configured fail closed when no provider invocation is
  available.
- Missing, unavailable, invalid, and cross-origin outcomes do not disclose the
  credential reference or value.

## Operator Configuration

Authentication is disabled when both properties for a provider are absent. If
authentication is enabled, its scheme and credential reference must both be
present and valid.

| Provider | Scheme property | Credential-reference property |
| --- | --- | --- |
| Fuseki | `textus.sie.fuseki.authentication.scheme` | `textus.sie.fuseki.authentication.credential-reference` |
| Chroma | `textus.sie.chroma.authentication.scheme` | `textus.sie.chroma.authentication.credential-reference` |

Supported scheme values are `bearer`, `basic`, and `api-key`. Credential
references must use the fixed
`config-key/textus.sie.provider-secret.<provider>` namespace.

For CAR/SAR execution, the four metadata properties above and the referenced
credential key are CNCF resolved configuration. The ActionCall internal DSL
resolves the scheme/reference pair for each call and treats that result as
authoritative; it does not fall back to ambient JVM properties or environment
variables. The referenced credential value is resolved separately immediately
before each provider attempt.

Direct standalone runtime construction retains system-property and equivalent
uppercase-underscore environment compatibility. That loader can construct the
same typed provider metadata, but its result is not the CAR/SAR ActionCall
configuration source.

For CAR/SAR execution, an incomplete pair, unsupported scheme, empty value, or
invalid reference fails the provider call before credential resolution or
transport. The standalone loader rejects the same invalid metadata during
runtime construction. Neither failure reflects the submitted scheme or
reference. The resulting typed metadata is carried separately for Fuseki and
Chroma and never enters provider diagnostics.

## Evidence

`ProviderEndpointSecuritySpec` verifies:

- loopback HTTP admission and production HTTPS allowlisting;
- rejection of non-loopback HTTP and unlisted HTTPS origins;
- rejection of loopback-shaped DNS names and non-following redirect behavior;
- rejection and non-reflection of URI credentials, queries, and fragments;
- origin-only HTTP failure diagnostics;
- propagation of one endpoint policy through runtime configuration, descriptor,
  factory, and both external provider boundaries.

`HttpDriverSpec` verifies that the CNCF URL-connection driver preserves a 307
response and performs no target request when `http.follow-redirects=false`.

`ProviderAuthenticationSpec` verifies:

- all three supported schemes from an opaque execution-control resolver;
- rejection of credential references outside the fixed secret namespace;
- exact-origin authorization before credential resolution;
- missing and invalid credential redaction;
- provider-owned Fuseki and Chroma header injection on execution-aware calls;
- credential re-resolution for every retry attempt;
- fail-closed compatibility calls without an execution context.

`ComponentFactorySpec` verifies that the generated SemanticRetrieval rebuild
ActionCall selects the execution-aware external-provider path. Its controlled
CNCF fallback identifier is observable when Chroma omits `jobId`; the direct
compatibility path would produce the distinct `chroma-legacy-*` identifier. The
same scenario resolves a Chroma API key from CNCF execution configuration and
observes it only on the intended outbound request.

`SemanticIntegrationRuntimeSpec` verifies that explicit standalone properties
for both providers load into typed configuration and descriptor fields, while
incomplete or unsupported metadata fails without reflecting submitted values.
