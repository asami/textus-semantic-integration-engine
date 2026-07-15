# Provider Administration Procedures

## Status

This document defines the `P5-42` RDF, Vector, and optional HTML ingestion
contract owned by `SemanticIntegrationEngine.KnowledgeStoreAdmin`.

## Administration Boundary

Provider preparation is an explicit, non-MCP component operation. Physical
provider selection and logical source ownership are separate:

| Operation | Physical target | Logical ownership | Input material |
|---|---|---|---|
| `initializeFuseki` | Fuseki `endpoint` plus `dataset` | RDF named graph `datasetId` | one site JSON-LD document plus optional ontology TTL documents |
| `initializeChroma` | Chroma `endpoint` plus `collection` | Vector metadata `datasetId` | one explicitly selected source document |
| `indexHtmlSite` | runtime-selected Vector provider | Vector metadata `datasetId` | rendered same-origin HTML pages discovered from one site JSON-LD manifest |
| `ingestBokKnowledgeSource` | runtime-selected RDF and Vector providers | dataset IDs derived from BoK metadata resources | glossary and CAR/SAR publication metadata only |

The shared default for SimpleModeling RDF and Vector source metadata is
`urn:textus:sie:simplemodeling-site`. Optional rendered HTML uses the distinct
default `urn:textus:sie:html-site`; it must not silently replace the metadata
generation.

## RDF Procedure

`initializeFuseki` validates `datasetId` as an absolute HTTP(S) or URN IRI. It
counts only that named graph. Unless `skipIfNotEmpty` accepts an existing graph,
the command:

1. fetches the configured JSON-LD and every declared TTL source through the
   ActionCall execution context before provider mutation;
2. clears only `GRAPH <datasetId>`;
3. posts JSON-LD and every configured TTL source to that graph;
4. fails when any declared source cannot be fetched or loaded;
5. reads the named-graph triple count back before reporting success.

No synthesized fallback RDF is inserted after a source failure. Repeating the
same command is a source-owned replacement rather than an append-only import.

## Vector Procedure

`initializeChroma` registers the source for later provider rebuilds, then
replaces one `VectorDataset` through `VectorDbProvider`. The requested chunking
parameters are resolved through the CNCF execution policy. Completion requires
`inspectDataset(datasetId)` to return the expected source document identity.
An unavailable source fails the command; no fallback document is synthesized.

`collection` remains a deployment choice. It is not used as source identity and
must not replace `datasetId` in migration, verification, or cleanup records.

## Optional HTML Procedure

`indexHtmlSite` remains opt-in. It follows only distinct same-origin `.html`
resources, extracts visible main content, replaces one Vector dataset, and
requires exact inventory read-back for every generated document identity.

Normal `ingestBokKnowledgeSource` reads explicit glossary and CAR/SAR metadata.
It does not invoke `indexHtmlSite`, fetch rendered glossary pages, or use
`urn:textus:sie:html-site`. This metadata-only behavior is the default for BoK
operation and MCP knowledge publication.

## Result And Failure Contract

All three provider procedures return `JobResultResponse`. Job IDs come from the
CNCF execution context. Status includes the logical dataset ID where applicable,
and `processedCount` is based on verified provider records. Fetch, validation,
provider mutation, and inventory failures remain failed administration calls;
they are not converted into successful partial ingestion.

These operations remain excluded from service/operation MCP-ready policy. P5-43
owns deployment configuration, credentials, container startup ordering, staged
rollout, rollback, cleanup, and a live operator dry run.

## Executable Evidence

- `ComponentFactorySpec` proves source-owned Fuseki clear/load/count behavior
  and Chroma dataset replacement plus exact inventory read-back.
- `HtmlSiteIndexerSpec` proves bounded optional HTML replacement and proves that
  default BoK metadata ingestion performs no rendered-page fetch.
- `ProviderDatasetMigrationSpec` proves the shared exact inventory contract used
  before provider binding switches.
