package com.mefabc24.strata.render

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.mefabc24.strata.iso.IsoProjection
import com.mefabc24.strata.iso.TileGeometry
import com.mefabc24.strata.lighting.Lighting
import com.mefabc24.strata.render.entity.EntityVisual
import com.mefabc24.strata.render.`object`.ObjectVisual
import com.mefabc24.strata.render.preview.PlacementPreview
import com.mefabc24.strata.testing.TestGdxEnvironment
import com.mefabc24.strata.testing.recordSpriteColors
import com.mefabc24.strata.testing.recordSprites
import com.mefabc24.strata.world.Entity
import com.mefabc24.strata.world.EntityPosition
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ObjectTintTest {
    private object Ground : Tile
    private object Walker : Entity
    private class Building : Placeable {
        override val footprint = Footprint.square(1)
    }

    private val lighting = Lighting()
    private val world = World(4, 4) { _, _ -> Ground }
    private val back = assertNotNull(world.place(Building(), 0, 0))
    private val middle = assertNotNull(world.place(Building(), 1, 1))
    private val front = assertNotNull(world.place(Building(), 3, 3))
    private lateinit var texture: Texture
    private lateinit var renderer: IsoWorldRenderer

    @BeforeTest
    fun createRenderer() {
        TestGdxEnvironment.install()
        world.addEntity(Walker, EntityPosition(2.5f, 2.5f))
        val pixmap = Pixmap(32, 24, Pixmap.Format.RGBA8888)
        texture = Texture(pixmap)
        pixmap.dispose()
        renderer = IsoWorldRenderer(
            projection = IsoProjection(TileGeometry(32f, 24f)),
            lighting = lighting
        )
    }

    @AfterTest
    fun disposeRenderer() {
        renderer.dispose()
        texture.dispose()
    }

    @Test
    fun `only the tinted object changes color and can be reset`() {
        assertColors(WHITE, WHITE, WHITE, WHITE)

        middle.tint = HIGHLIGHT
        assertColors(WHITE, HIGHLIGHT, WHITE, WHITE)

        back.tint = Color.RED
        assertColors(Color.RED, HIGHLIGHT, WHITE, WHITE)

        middle.tint = null
        back.tint = null
        assertNull(middle.tint)
        assertColors(WHITE, WHITE, WHITE, WHITE)
    }

    @Test
    fun `the tint of the last sprite does not leak into the next frame`() {
        front.tint = HIGHLIGHT
        assertColors(WHITE, WHITE, WHITE, HIGHLIGHT)
        assertColors(WHITE, WHITE, WHITE, HIGHLIGHT)
    }

    @Test
    fun `lighting renders with the same sprite colors`() {
        lighting.enabled = true
        middle.tint = HIGHLIGHT

        assertColors(WHITE, HIGHLIGHT, WHITE, WHITE)
    }

    @Test
    fun `previews keep their own colors and do not affect tinted objects`() {
        middle.tint = HIGHLIGHT
        val preview = PlacementPreview(middle, valid = false)

        assertColors(
            WHITE, HIGHLIGHT, WHITE, WHITE, preview.style.invalidColor,
            previews = listOf(preview)
        )
    }

    @Test
    fun `tinting changes neither sprites nor the render plan nor draw calls`() {
        val sprites = recordSprites { render() }
        val drawCalls = renderer.stats.drawCalls
        val version = world.objectVersion

        middle.tint = HIGHLIGHT

        assertEquals(sprites, recordSprites { render() })
        assertEquals(drawCalls, renderer.stats.drawCalls)
        assertEquals(0, renderer.stats.staticPlanUpdates)
        assertEquals(version, world.objectVersion)
    }

    @Test
    fun `the tint stays with a relocated object`() {
        middle.tint = HIGHLIGHT
        assertTrue(world.relocate(middle, TilePosition(0, 1)))
        assertEquals(HIGHLIGHT, middle.tint)
    }

    @Test
    fun `colors are copied and limited to the valid range`() {
        val color = Color(0.5f, 0.5f, 0.5f, 0.5f)
        middle.tint = color
        color.r = 0f
        middle.tint!!.g = 0f
        assertEquals(Color(0.5f, 0.5f, 0.5f, 0.5f), middle.tint)

        middle.tint = Color().apply { r = 4f; g = -1f; b = 1f; a = 2f }
        assertEquals(Color(1f, 0f, 1f, 1f), middle.tint)

        assertFailsWith<IllegalArgumentException> {
            middle.tint = Color().apply { r = Float.NaN }
        }
        assertEquals(Color(1f, 0f, 1f, 1f), middle.tint)
    }

    private fun assertColors(
        vararg expected: Color,
        previews: List<PlacementPreview> = emptyList()
    ) {
        val actual = recordSpriteColors { render(previews) }
        assertEquals(expected.size, actual.size)
        expected.forEachIndexed { index, color ->
            assertTrue(
                color.isCloseTo(actual[index]),
                "Sprite $index is ${actual[index]} instead of $color."
            )
        }
    }

    /** Vertex colors have eight bits per channel, and alpha loses one more. */
    private fun Color.isCloseTo(other: Color): Boolean =
        listOf(r - other.r, g - other.g, b - other.b, a - other.a)
            .all { it in -0.01f..0.01f }

    private fun render(previews: List<PlacementPreview> = emptyList()) = renderer.render(
        world = world,
        camera = OrthographicCamera(400f, 400f).apply {
            position.set(0f, -40f, 0f)
            update()
        },
        textureFor = { _, _ -> null },
        objectVisualFor = { ObjectVisual(TextureRegion(texture)) },
        entityVisualFor = { EntityVisual(TextureRegion(texture)) },
        previews = previews
    )

    private companion object {
        val WHITE = Color(1f, 1f, 1f, 1f)
        val HIGHLIGHT = Color(1f, 0.8f, 0.2f, 0.5f)
    }
}
