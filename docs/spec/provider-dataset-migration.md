# Provider Dataset Migration

## Status

This document defines the `P5-41` migration and verification contract for
standalone SIE provider data.

## Legacy Evidence

The standalone source at commit
`9ee84356d88c7f77d24fb386607de13967efda73` used Fuseki dataset `/ds` and loaded
`site.jsonld` plus ontology files into the default graph. It did not attach a
source-owned graph identity. Its Chroma collection was `simplemodeling`; legacy
`HtmlIndexer` records used `<page-url>#chunk-<index>` IDs with only URL and chunk
index metadata. The Chroma initialization hook was a no-op.

These stores cannot be adopted in place as current provider datasets:

- default-graph triples do not identify one replaceable source generation;
- legacy Chroma records do not carry `datasetId` ownership;
- a legacy Chroma collection does not carry the required embedding protocol,
  model, and dimensions metadata;
- copying old vectors could mix an unknown model space with the configured
  production embedding contract.

## Migration Decision

Rebuild from the canonical source is the standard path. Raw Chroma vectors are
never copied. Default-graph RDF may remain available during comparison, but the
current generation is rebuilt into a source-owned named graph.

The representative standalone HTML dataset uses the stable logical identity
`urn:textus:sie:html-site` on both provider sides:

- Fuseki named graph: `<urn:textus:sie:html-site>`;
- Chroma record metadata: `datasetId=urn:textus:sie:html-site`;
- Vector query scope: `sourceId=urn:textus:sie:html-site`.

The physical Fuseki dataset and Chroma collection remain deployment choices.
When the legacy `simplemodeling` Chroma collection exists, migration builds a
separate target such as `simplemodeling-v2`, verifies it, and only then changes
the provider binding. Reusing the legacy collection by silently adding new
metadata is prohibited.

## Rebuild And Verification Contract

`ProviderDatasetMigration.rebuildAndVerify` accepts normalized RDF and Vector
datasets with one byte-identical dataset ID. Before mutation it requires:

- non-empty and identical plan/RDF/Vector dataset IDs;
- unique expected RDF concept and Vector document IDs;
- every expected identity to exist in the replacement payload.

It then performs coordinated source replacement through
`ProviderDatasetLifecycle`. `RdfDbProvider.inspectDataset` enumerates exact
subject identities in the source-owned named graph, and
`VectorDbProvider.inspectDataset` enumerates exact document identities owned by
the same dataset ID. Semantic search results are not migration evidence because
ranking and result limits cannot prove dataset membership. The result is:

- `verified` only when publication completes and every expected identity is
  observed;
- `publication-degraded` when either provider replacement is incomplete;
- `verification-failed` when read-back fails or an expected identity is absent.

Repetition with the same normalized source and identity is an idempotent rebuild,
not a second migration generation.

## Operator Sequence

1. Snapshot the legacy Fuseki dataset and Chroma persistence directory.
2. Select a stable logical dataset ID from the canonical source contract.
3. Build a separate target Chroma collection with the configured embedding
   identity; retain the old collection unchanged.
4. Rebuild RDF and Vector datasets from canonical source metadata/content.
5. Verify expected RDF concept IDs and Vector document IDs through exact provider
   inventories.
6. Switch deployment bindings only after a `verified` result.
7. Retain the legacy stores for rollback until the staged rollout gate closes.

The concrete administration command and dry-run/operator workflow are completed
by `P5-42` and `P5-43`. This contract does not expose migration through MCP.

## Executable Evidence

`ProviderDatasetMigrationSpec` proves validation-before-mutation, idempotent
in-memory rebuild, missing-identity detection, and HTTP-shaped Fuseki named-graph
plus staged Chroma collection replacement/inventory read-back with one stable
dataset ID. The KS-14 adapter unit test proves that dataset inspection returns
deduplicated document identities and the owned chunk count.
