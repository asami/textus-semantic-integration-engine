# Development Script Prepare Separation Hygiene

Status: Open hygiene

## Finding

The normal server consumes a separately generated runtime classpath, but
`scripts/verify-car-runtime.sh` performs `cozyBuildCar` and classpath generation
inside the verification path, and debug/runtime helpers are not governed by a
single digest-backed preparation manifest. This is not yet the ArtScene
prepare/runtime ownership split.

## Required direction

- Move CAR build, dependency, demo-bundle, and runtime-evidence work into one
  bounded prepare entry routed through the serialized SBT runner.
- Keep runtime, MCP/demo, smoke, and verification entry points SBT-free after
  preparation.
- Detect absent or stale prepared evidence from explicit digests.
- Reuse current preparation across ordinary repair restarts.

## Completion evidence

Serialized preparation succeeds; maintained runtime/check paths are statically
SBT-free; current evidence runs; missing or stale evidence fails actionably
without implicit build work.
