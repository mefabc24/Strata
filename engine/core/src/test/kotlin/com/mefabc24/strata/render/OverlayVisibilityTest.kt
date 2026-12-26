package com.mefabc24.strata.render

import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.mefabc24.strata.debug.DebugWorldVisibilitySettings
import com.mefabc24.strata.iso.IsoProjection
import com.mefabc24.strata.iso.TileGeometry
import com.mefabc24.strata.testing.TestGdxEnvironment
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.World
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OverlayVisibilityTest {
    private object Ground : Tile
    private object Road : Tile
    private object Fog : Tile

    private val debugVisibility = DebugWorldVisibilitySettings()
    private val world = World(2, 2) { _, _ -> Ground }.apply {
        addOverlayLayer("roads")
        addOverlayLayer("fog")
        setOverlayTile("roads", 0, 0, Road)
        setOverlayTile("fog", 0, 0, Fog)
        setOverlayTile("fog", 1, 1, Fog)
    }
    private lateinit var texture: Texture
    private lateinit var renderer: IsoWorldRenderer

    @BeforeTest
    fun createRenderer() {
        TestGdxEnvironment.install()
        val pixmap = Pixmap(32, 24, Pixmap.Format.RGBA8888)
        texture = Texture(pixmap)
        pixmap.dispose()
        renderer = IsoWorldRenderer(
            projection = IsoProjection(TileGeometry(32f, 24f)),
            visibility = debugVisibility
        )
    }

    @AfterTest
    fun disposeRenderer() {
        renderer.dispose()
        texture.dispose()
    }

    @Test
    fun `layers are visible by default and toggle individually`() {
        assertEquals(listOf(Road, Fog, Fog), drawnOverlays())

        world.setOverlayLayerVisible("fog", false)

        assertTrue(world.isOverlayLayerVisible("roads"))
        assertFalse(world.isOverlayLayerVisible("fog"))
        assertEquals(listOf<Tile>(Road), drawnOverlays())
        assertEquals(1, renderer.stats.overlayTerrainDrawn)

        world.setOverlayLayerVisible("fog", true)
        assertEquals(listOf(Road, Fog, Fog), drawnOverlays())
    }

    @Test
    fun `hidden layers keep their tiles order and editability`() {
        world.setOverlayLayerVisible("roads", false)
        drawnOverlays()

        assertSame(Road, world.getOverlayTile("roads", 0, 0))
        assertEquals(3, world.overlayTileCount)
        assertEquals(listOf("roads", "fog"), world.overlayLayerIds)

        world.setOverlayTile("roads", 1, 1, Road)
        world.setOverlayLayerVisible("roads", true)

        assertEquals(listOf(Road, Fog, Road, Fog), drawnOverlays())
    }

    @Test
    fun `game and debug visibility are independent and both have to allow a layer`() {
        world.setOverlayLayerVisible("fog", false)
        debugVisibility.setOverlayLayerVisible("roads", false)
        assertEquals(emptyList(), drawnOverlays())

        assertTrue(world.isOverlayLayerVisible("roads"))
        assertTrue(debugVisibility.isOverlayLayerVisible("fog"))

        debugVisibility.showAll()
        assertFalse(world.isOverlayLayerVisible("fog"))
        assertEquals(listOf<Tile>(Road), drawnOverlays())

        world.setOverlayLayerVisible("fog", true)
        debugVisibility.terrainOverlaysVisible = false
        assertEquals(emptyList(), drawnOverlays())
        assertTrue(world.isOverlayLayerVisible("fog"))
    }

    @Test
    fun `visibility does not update the render plan`() {
        drawnOverlays()

        world.setOverlayLayerVisible("fog", false)
        drawnOverlays()

        assertEquals(0, renderer.stats.staticPlanUpdates)
    }

    @Test
    fun `unknown layers are rejected`() {
        assertFailsWith<IllegalArgumentException> { world.isOverlayLayerVisible("missing") }
        assertFailsWith<IllegalArgumentException> {
            world.setOverlayLayerVisible("missing", false)
        }
    }

    /** Renders a frame and returns the requested overlay tiles in order. */
    private fun drawnOverlays(): List<Tile> {
        val drawn = mutableListOf<Tile>()
        renderer.render(
            world = world,
            camera = OrthographicCamera(200f, 200f).apply {
                position.set(0f, -24f, 0f)
                update()
            },
            textureFor = { tile, _ ->
                if (tile !== Ground) drawn += tile
                TextureRegion(texture)
            }
        )
        return drawn
    }
}
