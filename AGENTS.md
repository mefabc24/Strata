# Working on Strata

Strata is a reusable isometric 2D engine in Kotlin on libGDX. Independent games consume it as Maven artifacts or through a composite build.

## Commands

Run from the repository root. The build uses a JDK 21 toolchain and downloads one if none is installed.

```shell
./gradlew test                             # all unit tests
./gradlew check                            # tests, and compiles the render benchmark
./gradlew :engine:core:test --tests "*PlacementRejectionTest"
./gradlew :sandbox:run                     # needs the local assets, see sandbox/ASSETS.md
./gradlew :engine:desktop:renderBenchmark  # see engine/desktop/src/benchmark/README.md
```

To try the artifacts in an external project, publish them to a temporary repository instead of the user's Maven Local:

```shell
./gradlew publishToMavenLocal "-Dmaven.repo.local=/absolute/temporary/path"
```

## Responsibilities

| Module | Contains | Must not contain |
| --- | --- | --- |
| `engine:core` | Generic runtime API | Desktop backends, game concepts |
| `engine:desktop` | LWJGL3 launcher, render benchmark | Engine logic |
| `engine:tools` | Build-time atlas packing | Runtime code |
| `sandbox` | Demonstration of the engine integration | Anything the engine depends on |

- Games define content, gameplay behavior and business rules. The engine only offers mechanisms.
- Developer tools in `strata.debug` stay independent of gameplay logic. Games connect to them through callbacks.

## Code

- Write clean, idiomatic Kotlin. Comments and KDoc are in English and explain contracts, ownership and non-obvious behavior.
- Read the existing implementation and its tests before changing anything.
- Prefer pragmatic solutions. Avoid speculative abstractions, new dependencies and unrelated refactoring.
- Keep ownership clear: whoever creates a disposable resource disposes it.
- Preserve source and binary compatibility of the public API where practical. External games compile against it, so keep everything else `internal`.

## Invariants

- Footprints are logical, sprite dimensions are visual. Neither derives rules for the other beyond default sizing.
- Picking uses the order, bounds and frames that rendering uses. Change them together.
- The object order is rebuilt only when `World.objectVersion` changes. Entities are inserted into it every frame and never reorder objects. The order does not depend on the camera.
- Do not allocate per tile, object or entity in rendering and picking paths without need.
- Simulation time drives entities and world animation. Real time drives camera, input, hover, previews and UI.
- Terrain is a flat base pass. Heights need an explicit architectural decision first.
- World coordinates have Y up, screen coordinates have Y down. `worldToScreen` is the inverse of `screenToWorld`.

## Documentation

- Public guides live in `Documentation/`, with `Documentation/README.md` as the index. Update them, their examples and the KDoc together with the public API.
- Never describe planned functionality as existing.
- Keep investigations, audits, benchmark results and temporary notes out of public guides and out of commits.
- Name versions only in `Documentation/Getting-Started.md`. Other guides refer to it.

## Verification

- Run the relevant tests before finishing and `./gradlew check` for cross-cutting changes.
- Investigate a failure before running it again. Never weaken a test to make it pass.
- Check visual changes in the Sandbox.
- Compare performance-sensitive changes with the render benchmark on the same machine.
- Check public API changes from a separate project. Code inside this repository can see `internal` declarations of its own module.

## Git

- Use Conventional Commits with a module scope, such as `feat(engine): ...`, `fix(sandbox): ...` or `docs(tools): ...`.
- Commit in small coherent steps. Keep tests separate from implementation commits.
- Preserve unrelated changes in the working tree.
- Do not push, tag, publish artifacts or change versions without explicit authorization.
