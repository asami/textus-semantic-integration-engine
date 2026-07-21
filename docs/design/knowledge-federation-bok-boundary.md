# Knowledge Federation and BoK Ownership Boundary

## Purpose

Separate knowledge-domain interpretation from provider-backed federation.
Textus SIE is the domain-neutral federation component. `textus-bok` is the BoK
domain component, and `textus-cbd-support` is the component-development detail
component.

## Ownership

| Component | Owned responsibility |
|---|---|
| Textus SIE | source and dataset federation, RDF/Vector provider isolation, indexing, hybrid retrieval, evidence/provenance transport, lifecycle, and provider status |
| `textus-bok` | BoK source interpretation, terminology, CAR/SAR existence records, domain match semantics, and BoK MCP operations |
| `textus-cbd-support` | component capabilities, dependencies, operations, artifacts, compatibility, manuals, and usage guidance |

SIE does not interpret `BokTerm`, `BokComponentProfile`, or
`ComponentReference`. A domain component converts its typed knowledge to the
provider-neutral federation contract before publication and interprets generic
retrieval evidence after retrieval.

CAR/SAR existence is BoK knowledge. `textus-bok` may return the minimal identity
and attributable evidence required for a handoff, but it does not copy CBD
contract or usage detail. CBD Support may resolve that identity independently;
it does not copy BoK terminology state.

## Dependency Direction

The allowed dependency direction is:

```text
textus-bok -> SIE component API -> SIE provider SPI -> provider implementation
```

The following dependencies are prohibited:

- SIE depending on `textus-bok`;
- `textus-bok` importing SIE runtime or provider SPI packages;
- `textus-bok` selecting or configuring Fuseki, Chroma, embedding, retry,
  circuit-breaker, or provider lifecycle implementations;
- SIE retaining BoK domain state after migration;
- either SIE or `textus-bok` copying CBD detail owned by
  `textus-cbd-support`.

This direction keeps provider substitution inside SIE and allows knowledge
domains other than BoK to use the same component contract.

## Component Boundary

SIE exposes two distinct surfaces:

- a provider-neutral component API for source-owned dataset replacement,
  removal, inspection, query, explanation, rebuild, and status;
- a generic read-only MCP surface for `query`, `explain`, and `status`.

Dataset administration operations are component operations but are never MCP
Ready. Concrete provider SPI models and configuration do not cross either
surface. The normative operation and data behavior is defined by
[`federation-component-contract.md`](../spec/federation-component-contract.md).

`textus-bok` exposes its own typed component and MCP operations. Its BoK source
reader uses the CNCF resource DSL, converts one source generation to generic
documents and assertions, and invokes the SIE component API. It keeps typed
domain matching and response construction in the BoK component.

## HTML Indexing

Optional rendered-page indexing remains SIE behavior because it is a generic
source adapter, not a BoK interpretation rule. The retained boundary is:

- `KnowledgeStoreAdmin.indexHtmlSite` is an explicit non-MCP administration
  command;
- `HtmlSiteIndexer` follows bounded same-origin HTML resources, delegates page
  extraction to `TextusScraperApi`, and publishes through the Vector provider
  abstraction;
- default BoK ingestion never invokes this command and never requires rendered
  HTML;
- the legacy `BokTermHtmlNormalizer` fallback moves with or is removed by the
  BoK migration and does not redefine generic HtmlIndexer ownership.

This preserves the standalone HtmlIndexer capability without coupling BoK
metadata ingestion to page rendering.

## MCP Ownership

After migration, SIE MCP publishes only generic knowledge retrieval. The BoK
component publishes:

- `searchTerms`;
- `explainTerm`;
- `searchComponentReferences`;
- `getComponentReference`.

All administration and mutation operations are denied by service/operation MCP
policy. CAR and SAR configuration may narrow publication but cannot broaden it.
When SIE, `textus-bok`, and CBD Support are main components of one SAR, CNCF
projects their independently owned tools through shared `/mcp` discovery.

## Migration

Removal of the current SIE BoK CML is an ABI change. Migration proceeds without
a reverse compatibility dependency:

1. Add and validate the generic SIE component contract while retaining the
   current SIE BoK surface.
2. Implement `textus-bok` against that contract and prove result parity against
   the canonical BoK fixture.
3. Compose both surfaces in a temporary migration SAR and move scripts, Codex
   configuration, and `cncf-bok-*` skills to the BoK-owned operations.
4. Verify supported consumers no longer invoke the SIE BoK operations.
5. Remove BoK operations, models, state, and active behavioral specifications
   from SIE while preserving historical phase records.

The temporary parallel surface is migration evidence only. It is not a
permanent duplicate knowledge owner or a promise of indefinite ABI
compatibility.

## Completed Extraction Inventory

The Phase 6 extraction removed from SIE:

- CML operations `searchTerms`, `explainTerm`,
  `searchComponentReferences`, `getComponentReference`, and
  `ingestBokKnowledgeSource`;
- CML `Bok*` and component-reference request, response, datatype, and entity
  definitions;
- runtime readers, projections, catalogs, metadata models, provider publishers,
  and resource access under `Bok*` and `BokComponent*` names;
- BoK dispatch and state in `ComponentFactory` and the primary component's MCP
  operation allowlist;
- BoK fixtures, probes, active specifications, and executable specifications.

BoK-owned fixtures and operational probes now live in `textus-bok`. The
representative SAR loads SIE, `textus-bok`, CBD Support, and scraper CARs as
distinct components and publishes their independent read tools on the standard
SIE endpoint `http://127.0.0.1:18005/mcp`.

The retained generic baseline includes `SemanticIntegrationRuntime`,
KnowledgeSpace projection, provider dataset lifecycle, RDF DB and Vector DB
SPI, in-memory providers, Fuseki and Chroma adapters, embedding/chunking,
resilience, security, capacity, rebuild, evidence, and status behavior.
