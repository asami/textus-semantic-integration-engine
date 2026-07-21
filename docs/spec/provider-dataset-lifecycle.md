# Provider Dataset Lifecycle

## Status

This document defines the Phase 5 source-owned RDF and Vector dataset lifecycle
contract implemented under `P5-32`.

## Ownership Identity

- One logical source generation owns one non-empty dataset ID.
- Coordinated RDF and Vector replacement requires byte-identical dataset IDs.
- An ID mismatch fails before either provider mutation starts.
- Fuseki maps the ID to one named graph; Chroma maps it to one complete document
  set. Provider-specific physical names remain behind their SPI boundaries.

## Replacement And Retry

- Replacement means complete source replacement, not append.
- Repeating replacement with the same ID and generation is idempotent.
- RDF and Vector outcomes are both retained when one provider fails.
- A provider success result must repeat the requested dataset ID. A mismatched
  result is converted to that provider's failed outcome and cannot make the
  aggregate complete.
- The aggregate state is `complete` only when neither provider reports an error
  or a `failed`, `degraded`, or `unavailable` mutation status.
- A degraded caller retries the complete source generation. Already successful
  replacement may run again because source replacement is idempotent; retry does
  not append records or create a second generation.
- Domain catalogs may advance only after coordinated publication is complete,
  so domain records never point at a failed provider generation.

## Rebuild And Cleanup

- Vector rebuild derives chunks from the currently owned source and dataset
  records. It does not create another ownership identity.
- Dataset-scoped rebuild replaces only that dataset's derived chunks.
- Removal is idempotent and attempts both providers even when one removal fails.
- A degraded removal is retried with the same dataset ID.
- After both removals complete, later rebuild cannot recreate the removed
  dataset because no owned source record remains.

## Evidence

- `ProviderDatasetLifecycleCoordinationSpec` rejects mismatched request IDs
  before either in-memory provider owns a dataset and degrades a provider that
  returns a different result ID.
- `ProviderDatasetLifecycleSpec` proves Fuseki named-graph replacement/removal
  and Chroma complete document-set replacement, source-scoped rebuild, and
  removal through HTTP-shaped provider boundaries.
- `KnowledgeFederationRuntimeSpec` proves fail-once Vector replacement,
  idempotent convergence, inventory-loss degradation, removal, and no
  post-cleanup resurrection.
- `ProviderDatasetLifecycleCoordinationSpec` proves one-sided failures cannot
  report a complete coordinated generation.

This lifecycle contract does not define provider credentials, TLS, or outbound
origin policy; those belong to `P5-33`.
