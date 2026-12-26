package com.mefabc24.strata.tools.atlas

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.utils.GdxNativesLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.io.path.deleteExisting
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.BeforeTest
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextureAtlasPackerTest {
    @BeforeTest
    fun loadNatives() {
        GdxNativesLoader.load()
    }

    @Test
    fun `invalid source and atlas name fail clearly`() = withTemporaryDirectory {
        val missing = resolve("missing")
        val output = resolve("output")

        assertFailsWith<IllegalArgumentException> {
            TextureAtlasPacker.pack(config(missing, output))
        }

        val sourceFile = resolve("source-file").createFile()
        assertFailsWith<IllegalArgumentException> {
            TextureAtlasPacker.pack(config(sourceFile, output))
        }

        val empty = resolve("empty").createDirectories()
        assertFailsWith<IllegalArgumentException> {
            TextureAtlasPacker.pack(config(empty, output))
        }
        assertFailsWith<IllegalArgumentException> {
            TextureAtlasPacker.pack(config(empty, output, " "))
        }
    }

    @Test
    fun `static and indexed sources produce Strata compatible metadata`() =
        withTemporaryDirectory {
            val source = resolve("source").createDirectories()
            val output = resolve("runtime/atlas")
            writePng(source.resolve("grass.png"), 5, 3)
            writePng(source.resolve("house.png"), 4, 6)
            repeat(3) { index ->
                writePng(source.resolve("water_$index.png"), 3, 2)
            }

            val result = TextureAtlasPacker.pack(config(source, output))
            val data = TextureAtlas.TextureAtlasData(
                FileHandle(result.metadata.toFile()),
                FileHandle(output.toFile()),
                false
            )

            assertTrue(output.toFile().isDirectory)
            assertTrue(result.metadata.toFile().isFile)
            assertTrue(result.pages.isNotEmpty())
            assertEquals(Texture.TextureFilter.Nearest, data.pages.first().minFilter)
            assertEquals(Texture.TextureFilter.Nearest, data.pages.first().magFilter)

            val grass = data.regions.single { it.name == "grass" }
            assertEquals(5, grass.width)
            assertEquals(3, grass.height)
            assertEquals(grass.width, grass.originalWidth)
            assertEquals(grass.height, grass.originalHeight)
            assertFalse(grass.rotate)
            assertEquals(0, grass.degrees)
            assertEquals(0f, grass.offsetX)
            assertEquals(0f, grass.offsetY)

            assertTrue(data.regions.any { it.name == "house" })
            assertEquals(
                listOf(0, 1, 2),
                data.regions.filter { it.name == "water" }.map { it.index }
            )

            val metadata = result.metadata.readText()
            assertTrue("grass" in metadata)
            assertTrue("water" in metadata)
            assertFalse("rotate: true" in metadata)
        }

    @Test
    fun `repacking removes stale pages and preserves unrelated output`() =
        withTemporaryDirectory {
            val source = resolve("source").createDirectories()
            val output = resolve("output").createDirectories()
            writePages(source, 3)
            output.resolve("other.png").writeText("unrelated")
            output.resolve("other.atlas").writeText("unrelated")

            val first = TextureAtlasPacker.pack(config(source, output))
            assertEquals(
                listOf("tiles.png", "tiles2.png", "tiles3.png"),
                first.pages.map(Path::name)
            )
            source.resolve("page1.png").deleteExisting()
            source.resolve("page2.png").deleteExisting()
            val second = TextureAtlasPacker.pack(config(source, output))

            assertEquals(listOf("tiles.png"), second.pages.map(Path::name))
            assertEquals(
                setOf("tiles.atlas", "tiles.png", "other.atlas", "other.png"),
                output.fileNames()
            )
            assertTrue(second.metadata.isRegularFile())
        }

    @Test
    fun `packing keeps atlases whose names overlap`() = withTemporaryDirectory {
        val single = resolve("single").createDirectories()
        val multiple = resolve("multiple").createDirectories()
        val output = resolve("output")
        writePng(single.resolve("grass.png"), 2, 2)
        writePages(multiple, 2)

        TextureAtlasPacker.pack(config(single, output, "tiles2"))
        TextureAtlasPacker.pack(config(single, output, "tiles-3"))
        val others = output.contents()
        val tiles = TextureAtlasPacker.pack(config(multiple, output))

        // The usual name of the second page is taken by the other atlas.
        assertEquals(listOf("tiles.png", "tiles3.png"), tiles.pages.map(Path::name))
        assertEquals(others, output.contents().filterKeys(others::containsKey))
        assertLoadable(output, "tiles", "tiles2", "tiles-3")

        TextureAtlasPacker.pack(config(multiple, output))
        assertEquals(others, output.contents().filterKeys(others::containsKey))
        assertEquals(others.size + 3, output.fileNames().size)

        TextureAtlasPacker.clean(output, "tiles")
        assertEquals(others, output.contents())
    }

    @Test
    fun `packing the shorter page name does not replace a page of another atlas`() =
        withTemporaryDirectory {
            val single = resolve("single").createDirectories()
            val multiple = resolve("multiple").createDirectories()
            val output = resolve("output")
            writePng(single.resolve("grass.png"), 2, 2)
            writePages(multiple, 2)

            TextureAtlasPacker.pack(config(multiple, output, "tiles"))
            val tiles = output.contents()
            repeat(2) { TextureAtlasPacker.pack(config(single, output, "tiles2")) }

            assertEquals(tiles, output.contents().filterKeys(tiles::containsKey))
            assertLoadable(output, "tiles", "tiles2")

            TextureAtlasPacker.clean(output, "tiles2")
            assertEquals(tiles, output.contents())
        }

    @Test
    fun `pages of a name ending in a digit are removed as well`() =
        withTemporaryDirectory {
            val source = resolve("source").createDirectories()
            val output = resolve("output")
            writePages(source, 2)

            val result = TextureAtlasPacker.pack(config(source, output, "tiles2"))
            assertEquals(
                listOf("tiles2-2.png", "tiles2.png"),
                result.pages.map(Path::name)
            )

            val removed = TextureAtlasPacker.clean(output, "tiles2")
            assertEquals(
                setOf("tiles2.atlas", "tiles2-2.png", "tiles2.png"),
                removed.map(Path::name).toSet()
            )
            assertEquals(emptySet(), output.fileNames())
        }

    @Test
    fun `files that no metadata assigns to the atlas are never removed`() =
        withTemporaryDirectory {
            val source = resolve("source").createDirectories()
            val output = resolve("output").createDirectories()
            writePng(source.resolve("grass.png"), 2, 2)
            for (name in listOf("tiles.jpg", "tiles2.png", "tiles-7.png", "TILES9.jpeg")) {
                output.resolve(name).writeText("not generated")
            }
            val unrelated = output.contents()

            repeat(2) { TextureAtlasPacker.pack(config(source, output)) }
            assertEquals(unrelated, output.contents().filterKeys(unrelated::containsKey))

            TextureAtlasPacker.clean(output, "tiles")
            assertEquals(unrelated, output.contents())
        }

    @Test
    fun `cleaning hand written metadata keeps shared and foreign images`() =
        withTemporaryDirectory {
            val output = resolve("output").createDirectories()
            output.resolve("objects").createDirectories()
                .resolve("house.png").writeText("source image")
            output.resolve("house.png").writeText("source image")
            output.resolve("demo.png").writeText("shared")
            output.resolve("demo.atlas")
                .writeText("objects/house.png\n\nhouse.png\n\ndemo.png\n")
            output.resolve("copy.atlas").writeText("demo.png\n")

            val removed = TextureAtlasPacker.clean(output, "demo")

            assertEquals(listOf("demo.atlas"), removed.map(Path::name))
            assertEquals(
                setOf("objects", "house.png", "demo.png", "copy.atlas"),
                output.fileNames()
            )
            assertTrue(output.resolve("objects/house.png").isRegularFile())
        }

    /** Writes images that each need a page of their own and are not merged. */
    private fun writePages(source: Path, count: Int) = repeat(count) { index ->
        writePng(source.resolve("page$index.png"), 1500, 1500, red = index / 10f)
    }

    private fun assertLoadable(output: Path, vararg atlases: String) =
        atlases.forEach { name ->
            val data = TextureAtlas.TextureAtlasData(
                FileHandle(output.resolve("$name.atlas").toFile()),
                FileHandle(output.toFile()),
                false
            )
            assertTrue(data.pages.all { it.textureFile.exists() })
        }

    private fun Path.fileNames(): Set<String> =
        listDirectoryEntries().map(Path::name).toSet()

    private fun Path.contents(): Map<String, List<Byte>> =
        listDirectoryEntries().associate { it.name to it.readBytes().toList() }

    private fun config(
        source: Path,
        output: Path,
        name: String = "tiles"
    ) = AtlasPackingConfig(source, output, name)

    private fun writePng(path: Path, width: Int, height: Int, red: Float = 1f) {
        val pixmap = Pixmap(width, height, Pixmap.Format.RGBA8888)
        try {
            pixmap.setColor(red, 1f, 1f, 1f)
            pixmap.fill()
            PixmapIO.writePNG(FileHandle(path.toFile()), pixmap)
        } finally {
            pixmap.dispose()
        }
    }

    private fun withTemporaryDirectory(block: Path.() -> Unit) {
        val directory = Files.createTempDirectory("strata-packer-test")
        try {
            directory.block()
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
