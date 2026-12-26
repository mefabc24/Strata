package com.mefabc24.sandbox

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Checks that a fresh checkout contains every file the Sandbox loads.
 *
 * The tests look at the source directories instead of the class path, where
 * ignored local artwork would hide a missing placeholder.
 */
class SandboxAssetsTest {
    private val placeholders = File("src/main/placeholder-assets")
    private val resources = File("src/main/resources")

    @Test
    fun `every registered image and sound has a placeholder`() {
        val registered = File("src/main/kotlin/com/mefabc24/sandbox/registration")
            .walk()
            .filter(File::isFile)
            .flatMap { ASSET_PATH.findAll(it.readText()) }
            .map { it.groupValues[1] }
            .toSet()

        assertTrue(registered.size > 10, "The registrations were not found.")
        assertEquals(
            emptyList(),
            registered.filter { path ->
                ASSET_DIRECTORIES.none { placeholders.resolve(it).resolve(path).isFile }
            }
        )
    }

    @Test
    fun `every atlas page is part of the repository`() {
        val pages = resources.resolve("sandbox.atlas").readLines()
            .map(String::trim)
            .filter { it.endsWith(".png") }

        assertTrue(pages.isNotEmpty())
        assertEquals(emptyList(), pages.filterNot { placeholders.resolve(it).isFile })
        assertTrue(resources.resolve("atlas/tiles.png").isFile)
    }

    private companion object {
        val ASSET_PATH = Regex("\"([^\"]+\\.(?:png|wav|mp3|ogg))\"")

        /** Roots of sounds, objects, and entities in `SandboxGame`. */
        val ASSET_DIRECTORIES = listOf("", "objects", "entities")
    }
}
