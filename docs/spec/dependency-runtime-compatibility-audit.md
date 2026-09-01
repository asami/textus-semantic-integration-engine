# Dependency and Runtime Compatibility Audit

This specification records the Phase 5 `P5-50` audit, updated for the current
`0.2.0-SNAPSHOT` development line. `project.yaml` is the sole source of truth
for direct build dependencies, CAR-local libraries, and CNCF runtime
compatibility. `build.sbt` only projects that metadata into SBT.

## Contract Layers

| Layer | Current declaration | Purpose | Publication state |
|---|---|---|---|
| CAR coordinate | `textus-semantic-integration-engine:0.2.0-SNAPSHOT` | Current development artifact | Development-only; not publishable as the final CAR release |
| Language toolchain | Scala `3.3.8` | Compile/runtime binary target | Released |
| CNCF compile/test | `org.goldenport::goldenport-cncf:0.5.3-SNAPSHOT` | Exact API and runtime used for this development line | Development prerequisite owned by CNCF |
| CNCF CAR runtime | minimum/tested `0.5.3-SNAPSHOT` | Runtime contract declared by the current development metadata | Development-only compatibility declaration |
| Scraping component API | `org.simplemodeling.textus:Scraper:0.1.1-SNAPSHOT` | HTML fetch and visible-text extraction through `TextusScraperApi` | Development CAR dependency declared by sbt-cozy and the assembly descriptor |
| Test only | `org.scalatest::scalatest:3.2.19` | Executable specification framework | Not a CAR runtime dependency |
| CAR ABI dependencies | `TextusScraperApi` | Component-to-component HTML processing contract | Required socket resolved from the assembled scraper CAR |
| Generator toolchain | Cozy `0.3.3-SNAPSHOT`, sbt-cozy `0.1.20-SNAPSHOT` | CML generation, ABI generation, and CAR packaging | Development prerequisite; not a CAR runtime dependency |

The generated CAR descriptor carries component identity. The SIE build declares
the canonical Scraper CAR as `org.simplemodeling.textus:Scraper:0.1.1-SNAPSHOT`.
`project.yaml` carries the current development-line CNCF runtime compatibility
contract; the CAR catalog records that contract for published versions.
The component API descriptor carries the required `TextusScraperApi` socket.
`jsoup` is owned by the scraper CAR and is neither a direct SIE dependency nor
an SIE-bundled library. Cozy and sbt-cozy are generator tooling for CML/ABI/CAR
assembly, whereas the CNCF runtime and its transitive libraries are
platform-provided at runtime.

## Resolved Development Evidence

On 2026-07-16 JST,
`sbt "show Compile / dependencyClasspath"` resolved the direct CNCF
development artifact from the local development repository and showed its
transitive development artifacts `goldenport-core_3:0.4.1-SNAPSHOT` and
`simplemodeling-model_3:0.2.0-SNAPSHOT`. HTML interpretation is resolved through
the scraper component API rather than an SIE-local parser dependency.

The current CAR archive contains `component-descriptor.json`,
`component-dependencies.yaml`, and `abi-manifest.json`; it contains no runtime
JAR under `lib/`. This is intentional: the selected CNCF runtime supplies its
own libraries, while the assembled scraper component supplies HTML behavior.

## Release Preconditions

The current state is **NOT_RELEASE_READY** for a final CAR publication. This is
an audit result, not a defect in the development line. Before `P5-54` can pass,
the release owner must make and verify these decisions:

1. Select a released SIE coordinate and retain its generated ABI manifest under
   `src/main/car/<version>/abi-manifest.json`.
2. Select a published CNCF version, update the exact compile/test dependency,
   and replace the `SNAPSHOT` runtime minimum/tested declarations with the
   verified released runtime compatibility range.
3. Resolve the selected CNCF artifact and its transitive runtime dependencies
   through the normal repository path, not `.ivy2/local`; this includes the
   compatible released `goldenport-core` and `simplemodeling-model` artifacts.
4. Select published, compatible Cozy and sbt-cozy toolchain versions for the
   release build, or explicitly record an approved toolchain publication
   prerequisite before running CAR publish-readiness.
5. Verify that a clean assembly resolves `TextusScraperApi` from the declared
   scraper CAR and that SIE contains no direct `jsoup` dependency.

No action in this audit publishes a CAR, a library, a plugin, or a toolchain.
`P5-54` owns the later publish-readiness check and `P5-55` owns the explicit
publication decision record.

## Executable Evidence

`ProjectRuntimeCompatibilitySpec` verifies the current `project.yaml`
development/toolchain/runtime separation and the scraper component boundary.
`sbt test`, `cozyBuildCAR`, strict lint, runtime workflow, and
publish-readiness remain separate Phase 5 closure evidence; this audit does not
substitute for them.
