# Strata texture atlas tools

`engine/tools` converts a directory tree of PNG sources into a standard libGDX
TextureAtlas. Its defaults keep world visuals compatible with Strata: rotation
and whitespace trimming are disabled, and texture filtering is `Nearest`.

Kotlin usage:

```kotlin
TextureAtlasPacker.pack(
    AtlasPackingConfig(sourceDirectory, outputDirectory, "tiles")
)
```

Games need the packer only while building. Give it a configuration of its own, so
neither the tools nor `gdx-tools` reach the runtime classpath:

```kotlin
val atlasTools = configurations.create("atlasTools")

dependencies {
    implementation("com.mefabc24.strata:core:<version>")
    implementation("com.mefabc24.strata:desktop:<version>")

    add(atlasTools.name, "com.mefabc24.strata:tools:<version>")
}

tasks.register<JavaExec>("packTextures") {
    classpath = atlasTools
    mainClass.set("com.mefabc24.strata.tools.atlas.MainKt")
    args(
        file("src/main/assets-src/tiles").absolutePath,
        file("src/main/resources/atlas").absolutePath,
        "tiles"
    )
}
```

CLI usage:

```text
com.mefabc24.strata.tools.atlas.MainKt <sourceDir> <outputDir> <atlasName>
```

Cleanup CLI usage:

```text
com.mefabc24.strata.tools.atlas.CleanMainKt <outputDir> <atlasName>
```

Repacking removes only the existing `<atlasName>.atlas` and matching numbered
PNG pages before generating the new atlas.
