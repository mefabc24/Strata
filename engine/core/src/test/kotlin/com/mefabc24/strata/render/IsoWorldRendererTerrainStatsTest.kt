package com.mefabc24.strata.render

import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.mefabc24.strata.iso.IsoProjection
import com.mefabc24.strata.iso.TileGeometry
import com.mefabc24.strata.testing.TestGdxEnvironment
import com.mefabc24.strata.world.Entity
import com.mefabc24.strata.world.EntityPosition
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.World
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IsoWorldRendererTerrainStatsTest {

    @BeforeTest
    fun installTestEnvironment() {
        TestGdxEnvironment.install()
    }

    @Test
    fun `tracks drawn ground and overlay terrain separately`() {
        val pixmap = Pixmap(32, 24, Pixmap.Format.RGBA8888)
        val texture = Texture(pixmap)
        pixmap.dispose()
        val renderer = IsoWorldRenderer(
            IsoProjection(TileGeometry(32f, 24f))
        )

        try {
            val world = World(2, 2) { _, _ -> GroundTile }
            world.addOverlayLayer("decoration")
            world.setOverlayTile("decoration", 0, 0, OverlayTile)
            world.setOverlayTile("decoration", 1, 1, OverlayTile)
            world.place(TestPlaceable, 0, 0)
            world.addEntity(TestEntity, EntityPosition(0.5f, 0.5f))
            val camera = OrthographicCamera(200f, 200f).apply {
                position.set(0f, -24f, 0f)
                update()
            }

            renderer.render(
                world = world,
                camera = camera,
                textureFor = { _, _ -> TextureRegion(texture) }
            )

            assertEquals(4, renderer.stats.groundTerrainDrawn)
            assertEquals(2, renderer.stats.overlayTerrainDrawn)
            assertEquals(6, renderer.stats.terrainDrawn)
            assertEquals(8, renderer.stats.terrainChecked)
            assertEquals(4, renderer.stats.groundTerrainTotal)
            assertEquals(2, renderer.stats.overlayTerrainTotal)
            assertEquals(1, renderer.stats.objectsTotal)
            assertEquals(1, renderer.stats.entitiesTotal)
        } finally {
            renderer.dispose()
            texture.dispose()
        }
    }

    @Test
    fun `terrain outside the view is not checked on larger worlds`() {
        val texture = Texture(Pixmap(32, 24, Pixmap.Format.RGBA8888))
        val renderer = IsoWorldRenderer(
            IsoProjection(TileGeometry(32f, 24f))
        )

        fun checkedTiles(size: Int): Int {
            val center = IsoProjection(TileGeometry(32f, 24f)).tileToWorld(20, 20)
            renderer.render(
                world = World(size, size) { _, _ -> GroundTile },
                camera = OrthographicCamera(200f, 200f).apply {
                    position.set(center, 0f)
                    update()
                },
                textureFor = { _, _ -> TextureRegion(texture) },
                maxTerrainSpriteHeight = 24f
            )
            return renderer.stats.terrainChecked
        }

        try {
            val checked = checkedTiles(size = 41)

            assertTrue(checked <= renderer.stats.terrainDrawn * 2)
            assertEquals(checked, checkedTiles(size = 300))
        } finally {
            renderer.dispose()
            texture.dispose()
        }
    }

    private data object GroundTile : Tile
    private data object OverlayTile : Tile
    private data object TestPlaceable : Placeable {
        override val footprint = Footprint.square(1)
    }
    private data object TestEntity : Entity
}
