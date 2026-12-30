# Strata engine guide

Strata is a Kotlin/libGDX engine layer for finite isometric worlds. It provides multi-world management, screen navigation, world rendering, object placement, movable entities, pathfinding, input and picking, camera control, audio, debugging, and a high-level Kotlin UI layer. A game supplies its own worlds, content, rules, and controllers.

This guide is for developers building a game on the current `dev` implementation. It explains workflows and boundaries; KDoc remains the exact API reference.

## Reading order

The first four guides are the fastest route to a working game. Read the others when a topic comes up.

| | Guide | Topic |
| --- | --- | --- |
| 1 | [Getting Started](Getting-Started.md) | Installation, resources, and the first runnable application |
| 2 | [Architecture](Architecture.md) | Engine and game responsibilities, lifecycle, and ownership |
| 3 | [World and Coordinates](World-and-Coordinates.md) | `World`, positions, queries, changes, and projection |
| 4 | [Building a Game](Building-a-Game.md) | A complete small game that combines the systems below |

**World content**

- [Terrain](Terrain.md) — tile data, terrain registrations, changes, and overlay layers
- [Objects](Objects.md) — `Placeable`, footprints, registration, placing, moving, and tinting
- [Entities](Entities.md) — game entities and engine-owned `WorldEntity` state
- [Placement](Placement.md) — construction tools, previews, game rules, and rejection reasons
- [Movement and Pathfinding](Movement-and-Pathfinding.md) — path queries, traversal rules, and route following

**Presentation**

- [Rendering](Rendering.md) — tile geometry, anchoring, depth order, lighting, and performance
- [Visuals and Animation](Visuals-and-Animation.md) — animated, stateful, and directional visuals, and settings per state
- [Assets](Assets.md) — classpath paths, sheets, atlases, loading, and alpha masks
- [Texture-atlas tools](../engine/tools/README.md) — packing atlases in the build of a game
- [Display](Display.md) — monitors, window modes, and full screen
- [Camera](Camera.md) — movement, dragging, zoom, bounds, and viewports
- [Audio](Audio.md) — sounds, categories, music, and volume

**Interaction and flow**

- [Configuration](Configuration.md) — all blocks of the `Strata.configure` DSL
- [Input and Picking](Input-and-Picking.md) — bindings, event consumption, UI interaction, and pick modes
- [Screens and Worlds](Screens-and-Worlds.md) — navigation, overlays, and multiple worlds
- [UI](UI.md) — layouts, controls, themes, and world-anchored UI
- [High-resolution UI](High-Resolution-UI.md) — display scale, FreeType, frames, icons and migration
- [Events and Simulation](Events-and-Simulation.md) — event bus, pause, game speed, and fixed steps

**Quality**

- [Testing](Testing.md) — testing game logic without a window
- [Debugging](Debugging.md) — developer UI, diagnostics, and performance output
- [Troubleshooting](Troubleshooting.md) — symptoms, likely causes, and fixes
- [Recipes](Recipes.md) — short snippets for common tasks

## Terms

| Term | Meaning |
| --- | --- |
| Engine API | Public declarations of `engine:core` and `engine:desktop`. Guides describe only these. |
| Developer tools | The Tool Rail, Debug Window, and diagnostics in `strata.debug`. They are part of the engine, but meant for development, not for players. |
| Sandbox | A demonstration in this repository. It is not published, and a game cannot depend on its classes. |
| Game code | Everything the examples define themselves, such as `GameTile`, `House`, or `Wolf`. |

## About the examples

Blocks that begin with `package` are complete files. All others are excerpts: they assume imports, a running `strata`, and the game types named in the surrounding text. Registration calls belong in the matching block of `registrations {}`, and runtime calls in `onReady()` or later.
