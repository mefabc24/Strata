# Getting started

This chapter builds the smallest desktop application that displays a Strata world.

## Requirements

- JDK 21 for compiling and running
- Kotlin 2.4.0
- Gradle; the repository itself uses 9.6.0

libGDX 1.14.2 and the Kotlin standard library arrive as transitive dependencies.

## Install Strata

Strata has no remote artifact repository. A game consumes a local checkout, either directly or through artifacts published on the same machine.

| Artifact | Purpose | Brings along |
| --- | --- | --- |
| `com.mefabc24.strata:core` | The platform-independent engine | libGDX core and FreeType |
| `com.mefabc24.strata:desktop` | `DesktopLauncher` | `core`, the LWJGL3 backend, and desktop natives |
| `com.mefabc24.strata:tools` | Build-time atlas packing; see [its README](../engine/tools/README.md) | libGDX tools |

The version in this guide is the one declared in `engine/*/build.gradle.kts`. All three modules share it.

### Build script of the game

Both ways use the same `build.gradle.kts`:

```kotlin
plugins {
    kotlin("jvm") version "2.4.0"
    application
}

repositories {
    // Only needed for published artifacts, not for a composite build.
    mavenLocal {
        content { includeGroup("com.mefabc24.strata") }
    }
    mavenCentral()
}

val strataVersion = "0.4.0"

dependencies {
    implementation("com.mefabc24.strata:core:$strataVersion")
    implementation("com.mefabc24.strata:desktop:$strataVersion")
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass.set("example.MainKt")
}
```

The desktop dependency supplies both libGDX and FreeType desktop natives at
runtime in either setup. Other backends must supply matching natives if using
scalable fonts. Keep [atlas tools](../engine/tools/README.md) in a separate
build configuration.

### Migrating from 0.2.0 to 0.3.0

Update `strataVersion` for all three artifacts. Existing bitmap skins and
the default UI scale work unchanged. Follow the [UI migration guide](High-Resolution-UI.md#migration)
to adopt physical scaling, FreeType fonts and pixel-aligned drawables.

### Migrating from 0.3.0 to 0.4.0

Update `strataVersion` for all three artifacts. Everything is an addition: [`Display`](Display.md) for monitors and window modes, `DesktopSettings.resizable` and `windowMode`, and `StrataInput.addShortcutProcessor`.

### Option A: composite build

Use this while you follow the development of Strata. Gradle builds the engine together with the game, so changes in the checkout apply immediately and nothing has to be published. Place the checkout next to the game and use this `settings.gradle.kts`:

```kotlin
plugins {
    // Downloads JDK 21 if it is not installed.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "MyGame"
includeBuild("../Strata")
```

Gradle replaces the `com.mefabc24.strata` dependencies with the modules of the checkout. The requested version is ignored.

### Option B: Maven Local

Publish the engine from the Strata checkout:

```text
./gradlew publishToMavenLocal
```

This publishes `core`, `desktop`, and `tools` including their sources. The game uses the same `settings.gradle.kts` without `includeBuild`.

The version does not change with every commit. An artifact in Maven Local contains the state of the checkout at the time it was published, and may lack functionality described here even though its version matches. Publish again after updating the checkout. "Unresolved reference" errors for a documented function usually mean that the artifact is older than the documentation.

## Resources

Strata resolves runtime assets from the classpath. A minimal game can use:

```text
src/main/
├── kotlin/
│   └── example/
│       ├── MinimalGame.kt
│       └── Main.kt
└── resources/
    └── tiles/
        └── grass.png
```

`grass.png` is a tile image of the game. The example below expects 64×64 pixels: a 64×32 diamond as the top face, and 32 pixels for the front sides below it. For flat art that consists only of the 64×32 diamond, set the tile `height` to `32f`. See [Rendering](Rendering.md#tile-geometry).

`terrainDirectory = "tiles"` makes the file registration `"grass.png"` resolve to `tiles/grass.png`. Object and entity file sources work the same way with their own base directories. Atlas paths are scene-level classpath paths and do not receive a registry directory prefix.

## A complete minimal game

`MinimalGame.kt`:

```kotlin
package example

import com.mefabc24.strata.Strata
import com.mefabc24.strata.StrataGame
import com.mefabc24.strata.terrain.TerrainId
import com.mefabc24.strata.screen.ScreenId
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.World
import com.mefabc24.strata.world.WorldId

enum class Ground : TerrainId {
    GRASS
}

data class GroundTile(
    val terrain: Ground
) : Tile

class MinimalGame : StrataGame() {
    override val strata = Strata().configure {
        scene(
            terrainDirectory = "tiles",
            objectDirectory = "objects",
            entityDirectory = "entities"
        ) {
            registrations {
                terrain {
                    register(Ground.GRASS, "grass.png")
                }
            }

            rendering {
                tileGeometry {
                    width = 64f
                    height = 64f
                }
            }
        }
    }

    override fun onReady() {
        val world = World(width = 20, height = 20) { _, _ ->
            GroundTile(Ground.GRASS)
        }

        val worldId = WorldId("main")
        val screenId = ScreenId("gameplay")

        strata.worlds.register(
            id = worldId,
            world = world,
            terrainFor = { tile ->
                (tile as GroundTile).terrain
            }
        )
        strata.screens.register(screenId) {
            world(worldId)
        }
        strata.screens.navigate(screenId)
    }
}
```

`World` stores game-owned `Tile` values. `terrainFor` translates each tile into the registered `TerrainId` used by rendering. It runs while terrain is rendered, so every ground and overlay tile that may appear must map to a registered terrain ID.

`Main.kt` launches it through the desktop backend:

```kotlin
package example

import com.mefabc24.strata.desktop.DesktopLauncher

fun main() {
    DesktopLauncher.launch(MinimalGame()) {
        title = "My Strata Game"
        width = 1280
        height = 720
        vsync = true
        foregroundFps = 60
    }
}
```

Start it with `./gradlew run`. Move the camera with WASD or the middle mouse button, and zoom with the wheel.

`DesktopSettings` defaults to the values above except for the title, whose default is `"Strata Engine"`. A foreground FPS of `0` is accepted by the backend configuration. See [Display](Display.md) for full screen and other window modes.

## What happens at startup

Construction configures the game, `DesktopLauncher` creates `StrataEngine`, and libGDX calls the lifecycle. `StrataGame.create()` creates the shared scene before calling `onReady()`. Scene creation performs content registrations, loads assets synchronously, and prepares visuals. This is why world and screen registration belongs in `onReady()`, not inside the scene configuration block.

Strata updates active entity movement, the selected view, placement previews, and visible UI before calling the game hooks. Override `updateGame(simulationDelta)` for game progression and `updateRealTime(realDelta)` for other work that must continue while paused. Resize and disposal are forwarded automatically. Custom resources that Strata does not own, such as a supplied UI `Skin`, belong in `disposeGame()`.

Continue with [Architecture](Architecture.md) for ownership and lifecycle, or extend the example step by step in [Building a Game](Building-a-Game.md). [Configuration](Configuration.md) lists all setup blocks.
