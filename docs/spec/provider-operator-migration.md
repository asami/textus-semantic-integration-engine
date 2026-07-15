# Provider Operator Migration

## Status

This document defines the `P5-43` operator procedure for moving standalone SIE
provider use to the CAR administration boundary. It is intentionally separate
from MCP: provider mutation is an operator action, not a knowledge tool.

## Configuration And Credentials

CAR identity, version, and declared dependencies remain in `project.yaml`.
Provider configuration is resolved through the CAR/SAR execution configuration:

```text
textus.sie.fuseki.endpoint=https://fuseki.example/service
textus.sie.fuseki.dataset=ds
textus.sie.chroma.endpoint=https://chroma.example/service
textus.sie.chroma.collection=simplemodeling-v2
```

Use the opaque credential-reference contract in
[`provider-connection-security.md`](provider-connection-security.md) for
production authentication. Do not place a credential in an endpoint URI, a
command argument, a CAR descriptor, or a migration log. The dry-run tooling
rejects URI credentials, query parameters, and fragments.

## Startup And Readiness

1. Snapshot the legacy Fuseki data and Chroma persistence before changing any
   binding.
2. Start the target Fuseki and Chroma services. For the local KS-14 setup, run
   `docker/ks-14/scripts/start-stores.sh` and
   `docker/ks-14/scripts/check-stores.sh`.
3. Select a new Chroma collection such as `simplemodeling-v2`; do not modify
   the legacy `simplemodeling` collection in place.
4. Configure the CAR/SAR provider bindings and confirm typed provider status
   is ready before calling an administration operation.
5. Use `KnowledgeStoreAdmin.initialize-fuseki` and
   `KnowledgeStoreAdmin.initialize-chroma` to build source-owned data from the
   canonical source. These operations are intentionally not MCP-ready.

The physical provider endpoints remain deployment choices. The logical
`datasetId` is stable across the RDF named graph and Vector metadata.

## Isolated Dry Run

Run the local lifecycle from the CAR repository:

```sh
scripts/phase5/run-provider-migration-dry-run.sh
```

It starts the reusable KS-14 stores, then starts an owned local SIE server on
port `19537`. It calls the public `KnowledgeStoreAdmin` initialization routes
with the dedicated collection `simplemodeling-v2-dry-run` and dataset ID
`urn:textus:sie:dry-run:ks14`. The procedure checks the generated OpenAPI
routes, verifies exact Fuseki and Chroma ownership inventories, then removes
only that named graph and vector dataset. It stops only its owned SIE process;
the reusable store containers remain running.

The script prints `SIE_PROVIDER_MIGRATION_DRY_RUN_OK` followed by
`SIE_PROVIDER_MIGRATION_LIFECYCLE_OK` on success. It must never remove the
legacy default graph or records in the legacy `simplemodeling` collection.

The dry-run source is a temporary local fixture. It proves the administration
boundary and ownership cleanup path; it does not claim production source or
embedding parity.

## Staged Rollout, Coexistence, And Rollback

1. Keep the standalone Fuseki default graph and legacy Chroma collection
   readable while the new source-owned graph and staged collection are built.
2. Verify exact RDF concept identities and Vector document identities using
   provider inventories, rather than ranked retrieval output.
3. Verify provider status, bounded retrieval, and the intended MCP knowledge
   flow against the staged binding.
4. Change the CAR/SAR provider binding only after the staged evidence is
   recorded. Keep the legacy binding and snapshots throughout the rollback
   window.
5. Roll back by restoring the prior binding; do not delete staged or legacy
   provider data as part of rollback.
6. After the agreed rollback window, remove only source-owned named graphs and
   datasets whose identity and inventory have been recorded. Never bulk-delete
   a shared physical provider store.

The legacy default graph and Chroma records cannot be adopted as a current
source-owned generation. The data decision and identity rules are defined in
[`provider-dataset-migration.md`](provider-dataset-migration.md).

## Evidence And Limits

`scripts/phase5/test_provider_migration_dry_run.py` is an offline contract
test for dry-run isolation and result validation. The lifecycle script is the
environment-dependent proof: it requires Docker, available KS-14 ports, and
the current local SIE runtime dependencies. Production rollout still requires
operator approval, provider snapshots, and recorded staged evidence.
