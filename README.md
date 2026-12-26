# Strata

Strata is a Kotlin/libGDX engine layer for finite isometric worlds. It provides multi-world registration, screen navigation and overlays, terrain and layered world rendering, multi-tile object placement, movable entities and pathfinding, input and pixel-aware picking, camera controls, audio, debugging, and a high-level Kotlin UI API. Games retain ownership of their worlds, content types, rules, AI, and semantic states.

It is intended for 2D games on a logically flat isometric tile grid, such as city builders, management games, and tactics games. It does not provide terrain heights, entity collision, networking, or save games.

The repository currently targets JDK 21, Kotlin 2.4.0, and libGDX 1.14.2.

## Modules

- `engine:core` — platform-independent engine and public runtime API
- `engine:desktop` — LWJGL3 launcher
- `engine:tools` — Strata-compatible texture-atlas packing tools
- `sandbox` — runnable demonstration of the engine and its developer tools

## A minimal game

```kotlin
class MinimalGame : StrataGame() {
    override val strata = Strata().configure {
        scene(terrainDirectory = "tiles", objectDirectory = "objects") {
            registrations {
                terrain { register(Ground.GRASS, "grass.png") }
            }
        }
    }

    override fun onReady() {
        val world = World(width = 20, height = 20) { _, _ -> GroundTile(Ground.GRASS) }
        strata.worlds.register("main", world) { tile -> (tile as GroundTile).terrain }
        strata.worlds.activate("main")
    }
}

fun main() = DesktopLauncher.launch(MinimalGame()) { title = "My Strata Game" }
```

`Ground` and `GroundTile` are types of the game. [Getting Started](Documentation/Getting-Started.md) contains the complete program with its build files and imports.

## Use Strata in a game

There is no remote artifact repository yet. Consume a local checkout through a Gradle composite build, or publish it to Maven Local:

```text
./gradlew publishToMavenLocal
```

[Getting Started](Documentation/Getting-Started.md#install-strata) lists coordinates, repositories, and requirements for both ways.

## Documentation

The [documentation guide](Documentation/README.md) is the index and suggests a reading order. Good entry points are:

- [Getting Started](Documentation/Getting-Started.md) — installation and the first visible world
- [Building a Game](Documentation/Building-a-Game.md) — a small game with construction, a HUD, workers, and simulation
- [Architecture](Documentation/Architecture.md) — responsibilities, lifecycle, and ownership
- [Texture-atlas tools](engine/tools/README.md) — packing sprites at build time

The guides describe the current `dev` branch. KDoc remains the low-level API reference.

## Develop Strata

Building requires JDK 21, which Gradle downloads if it is missing:

```text
./gradlew test
./gradlew check
./gradlew :sandbox:run
```

`check` additionally compiles the [render benchmark](engine/desktop/src/benchmark/README.md). The Sandbox needs image and sound files that are not part of the repository; see its [asset notes](sandbox/ASSETS.md) and [placement demo](sandbox/README.md).

[AGENTS.md](AGENTS.md) describes conventions and invariants for contributors and coding agents.

## Icons

Icons by <a target="_blank" href="https://icons8.com">Icons8</a>
