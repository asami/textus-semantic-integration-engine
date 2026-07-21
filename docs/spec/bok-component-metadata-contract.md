# BoK Component Metadata Contract

Status: SUPERSEDED BY TEXTUS-BOK

This Phase 3 SIE-local contract is retained only as migration history. The
active BoK source and domain contract is owned by
`/Users/asami/src/dev2026/textus-bok/docs/spec/bok-domain-model.md`. SIE no
longer parses this metadata or exposes BoK operations.

## KnowledgeSource Resources

A BoK site advertises component publication metadata through
`metadata/cncf/knowledge-source.json` using
`schemaVersion = cncf.knowledge-source.v1`.

The following relative resource kinds form one component contract:

| Resource kind | Cozy publication type | Canonical path |
|---|---|---|
| `component-catalog-project` | `catalog-project` | `metadata/catalog/projects/<name>.json` |
| `component-project-metadata` | `project-metadata` | `metadata/projects/<name>/metadata.json` |
| `component-repository-artifact` | `repository-artifact` | `metadata/artifacts/repository/<name>.json` |
| `component-release-history` | `release-history` | `metadata/releases/<name>.json` |

Every resource uses `schema = cozy.publish-project.v1`. Resource `href` values
must be relative to the logical BoK resource root. SIE resolves that root only
through `ExecutionContext.resources`; the ingestion request's historical
`baseUri` field accepts an absolute URL or a standard
`urn:textus:<namespace>:<resource-id>`. A deployment binds the latter to its
provider/root configuration, while tests may bind the same logical URN to
in-memory content. SIE must not discover records from rendered HTML, follow an
absolute resource URI supplied by the manifest, or access filesystem/network
APIs directly.

`component-catalog-project` and `component-project-metadata` are required for a
component profile. Repository artifact and release history resources are
optional; their absence produces profile warnings rather than discarding a
valid component identity.

Cozy may additionally advertise generated repository indexes with resource kind
`component-reference-index`. The referenced document uses
`schemaVersion = cncf.component-reference-index.v1`, declares `kind = car` or
`kind = sar`, and contains only repository-backed existence references. SIE
normalizes those entries to component identity, kind, available versions, and
evidence. It does not treat them as evidence for capabilities, dependencies, or
usage. A complete four-resource profile for the same component and kind takes
precedence over its existence-only repository entry.

The component name encoded by the canonical resource path must equal the name
inside the document. Catalog and canonical project kinds must also agree and
must be `car` or `sar`. Schema, type, identity, and kind violations fail the
read deterministically.

## Current Producer Coverage

Current Cozy `cozy.publish-project.v1` output supplies component identity,
descriptive project fields, project version, build settings, publication path,
repository versions/files, and release versions. It does not currently publish
runtime compatibility, service/operation capabilities, component dependencies,
source commit provenance, or release publication timestamps through these four
resources.

SIE therefore preserves those normalized fields as optional enrichment. Their
absence in current live-shaped Cozy output is represented by profile warnings,
not inferred from development dependencies or fabricated from rendered pages.
When a compatible producer explicitly supplies enrichment, SIE reads these
paths:

- `project.runtime.cncf` for runtime compatibility;
- `project.services` or `project.capabilities` for capabilities;
- `project.dependencies` for component dependencies;
- root `sourceRepository`, `sourcePath`, and `sourceCommit` for provenance;
- `release.versions[].publishedAt` for release publication time.

Extending Cozy's canonical producer or advertising another authoritative
machine-readable resource is required before these enrichment fields can be
assumed available for every CAR/SAR profile.

## Normalized Profile

SIE normalizes the resource set into `BokComponentProfile` with:

- name, title, summary, description, kind, and organization;
- project version, available versions, and latest release;
- CNCF runtime minimum, maximum, excluded, and tested versions when published;
- service and operation capabilities when published;
- component dependencies when published;
- catalog, project, artifact, release, documentation, source, and BoK links;
- project/release freshness, publication evidence, source reference, and
  provenance;
- warnings for absent optional metadata and stale project/release version
  combinations.

The normal read path consumes metadata JSON only. It records CAR/SAR artifact
URIs but does not download or inspect archive binaries.

## Phase Boundary

This contract completes Phase 3 Subphase 3.2. Projection into KnowledgeSpace,
RDF DB/Vector DB publication, refresh, replacement, and removal behavior belong
to Subphase 3.3.
