# Strata texture atlas tools

`engine:tools` converts a directory tree of PNG sources into a standard libGDX TextureAtlas. Its settings keep world visuals compatible with Strata: rotation and whitespace trimming are disabled, and texture filtering is `Nearest`.

Atlases are optional. A game can register individual images, sprite sheets, and atlas regions side by side; see [Assets](../../Documentation/Assets.md). An atlas reduces texture changes while rendering, and therefore draw calls.

## Use it in a game project

A typical project keeps the source images outside the resources, so only the packed atlas is shipped:

```text
MyGame/
├── build.gradle.kts
└── src/main/
    ├── assets-src/world/        source images
    │   ├── grass.png
    │   ├── house.png
    │   ├── water_0.png
    │   └── water_1.png
    └── resources/atlas/         generated
        ├── world.atlas
        └── world.png
```

The packer is needed only while building. Give it a configuration of its own, so neither the tools nor `gdx-tools` reach the runtime classpath:

```kotlin
val atlasTools = configurations.create("atlasTools")

dependencies {
    // strataVersion and repositories: see Getting Started.
    add(atlasTools.name, "com.mefabc24.strata:tools:$strataVersion")
}

val packTextures = tasks.register<JavaExec>("packTextures") {
    group = "assets"
    classpath = atlasTools
    mainClass.set("com.mefabc24.strata.tools.atlas.MainKt")
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
    args(
        file("src/main/assets-src/world").absolutePath,
        file("src/main/resources/atlas").absolutePath,
        "world"
    )
}
```

[Getting Started](../../Documentation/Getting-Started.md#install-strata) contains the rest of the build script. `publishToMavenLocal` publishes the tools together with the engine, and a composite build includes them as well.

Run `./gradlew packTextures` after changing images and commit the result, or let the build generate it every time:

```kotlin
tasks.processResources { dependsOn(packTextures) }
```

## Register the regions

Region names are file names without extension. Atlas paths are classpath paths and are not prefixed with the directories of the scene:

```kotlin
registrations {
    terrain {
        registerAtlas(TerrainType.GRASS, atlas = "atlas/world.atlas", region = "grass")
        registerAnimatedAtlas(
            TerrainType.WATER,
            atlas = "atlas/world.atlas",
            region = "water",
            frameDuration = 0.3f
        )
    }
    objects {
        registerAtlas<House>("atlas/world.atlas", region = "house", factory = ::House)
    }
}
```

## Rules for source images

- **Names.** `water_0.png`, `water_1.png`, … become indexed frames of one region `water`, which `registerAnimatedAtlas` plays in ascending order. An underscore followed by digits at the end of a name is always treated as an index. Name a static image `house-2.png` rather than `house_2.png`. Region names are case-sensitive.
- **Subdirectories.** They become part of the region name: `buildings/house.png` is registered as `region = "buildings/house"`. Every directory gets pages of its own, so many small directories lead to more textures and draw calls.
- **Dimensions.** Every image keeps its full size including transparent borders, because Strata derives anchors, sizes, and alpha masks from it. All frames of an animation need identical dimensions. Terrain images need the proportions described in [Rendering](../../Documentation/Rendering.md#tile-geometry). Object sprites are aligned at the bottom edge, so do not leave unintended transparent rows there.
- **Size.** Pages have power-of-two sizes of up to 2048×2048 pixels. Larger images cannot be packed. If the images do not fit on one page or are spread over subdirectories, the packer creates `world2.png`, `world3.png`, …. All pages belong to the same `.atlas` file, and registrations do not change.
- **Filtering.** The atlas uses `Nearest`, which suits pixel art. The filter is stored in the `.atlas` file and applies to the whole page.
- **Padding.** Two pixels between regions prevent neighbors from bleeding into each other.

These settings are fixed. An atlas from another packer works too if rotation and whitespace trimming are disabled and animation frames are indexed.

## Call it from Kotlin

```kotlin
val result = TextureAtlasPacker.pack(
    AtlasPackingConfig(
        sourceDirectory = Path.of("src/main/assets-src/world"),
        outputDirectory = Path.of("src/main/resources/atlas"),
        atlasName = "world"
    )
)
println("${result.metadata}: ${result.pages.size} page(s)")
```

## Command line

```text
com.mefabc24.strata.tools.atlas.MainKt <sourceDir> <outputDir> <atlasName>
com.mefabc24.strata.tools.atlas.CleanMainKt <outputDir> <atlasName>
```

The first command packs, the second only removes generated files. The exit code is `2` for wrong arguments and `1` for a failure.

Both remove the previous version of the atlas: its metadata and the pages that this metadata lists. All other files stay, so several atlases can share an output directory, even with overlapping names such as `tiles` and `tiles2`.

- Page names are not fixed. The second page of `tiles` is usually `tiles2.png`, but gets the next free number if that file already exists. Always load atlases through their `.atlas` file.
- Pages without metadata are never removed. After deleting an `.atlas` file by hand, delete its pages by hand as well.

## Common problems

| Symptom | Cause |
| --- | --- |
| `Atlas source directory contains no PNG files` | Wrong source path. Relative paths depend on the working directory; pass absolute paths from Gradle. |
| A region is missing at scene creation | The name differs in case, contains a directory, or ended with an underscore and digits. The `.atlas` file is plain text and lists all regions. |
| A region is rejected as rotated or trimmed | The atlas comes from another packer with incompatible settings. |
| An animation reports missing or duplicate indexes | Frames are not named `name_0.png`, `name_1.png`, …. |
| The atlas file is not found | The registration path must be relative to the resource root, such as `atlas/world.atlas`. |
| `UnsupportedClassVersionError` while packing | The task runs on an older Java version. Set `javaLauncher` as shown above. |

The Sandbox uses the same setup in [`sandbox/build.gradle.kts`](../../sandbox/build.gradle.kts).
