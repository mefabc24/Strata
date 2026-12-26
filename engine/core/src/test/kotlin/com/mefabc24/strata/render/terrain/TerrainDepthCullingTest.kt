package com.mefabc24.strata.render.terrain

import com.badlogic.gdx.math.Rectangle
import com.mefabc24.strata.iso.IsoProjection
import com.mefabc24.strata.iso.TileGeometry
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TerrainDepthCullingTest {

    @Test
    fun `accounts for texture overhang above logical terrain`() {
        val depths = TerrainDepthCulling.visibleDepths(
            visibleBottom = -120f,
            visibleTop = -100f,
            tileHeight = 32f,
            logicalTileHeight = 64f,
            maxSpriteHeight = 160f,
            maxDepth = 398
        )

        assertTrue(2 in depths)
        assertTrue(8 in depths)
        assertTrue(14 in depths)
        assertFalse(15 in depths)
    }

    @Test
    fun `unknown sprite height preserves potentially visible deep terrain`() {
        val depths = TerrainDepthCulling.visibleDepths(
            visibleBottom = -120f,
            visibleTop = -110f,
            tileHeight = 32f,
            logicalTileHeight = 64f,
            maxSpriteHeight = Float.POSITIVE_INFINITY,
            maxDepth = 398
        )

        assertFalse(0 in depths)
        assertTrue(2 in depths)
        assertTrue(398 in depths)
    }

    @Test
    fun `compact geometry keeps padded terrain sprites visible`() {
        val depths = TerrainDepthCulling.visibleDepths(
            visibleBottom = -96f,
            visibleTop = -88f,
            tileHeight = 16f,
            logicalTileHeight = 24f,
            maxSpriteHeight = 32f,
            maxDepth = 20
        )

        assertTrue(10 in depths)
    }

    @Test
    fun `columns contain every visible tile and few others`() {
        for (seed in 0 until 300) {
            val random = Random(seed)
            val projection = IsoProjection(
                TileGeometry(
                    width = listOf(32f, 73.9f, 128f).random(random),
                    height = listOf(64f, 80f).random(random)
                )
            )
            val depth = random.nextInt(0, 400)
            // Whole tiles put the edges of the view exactly on tile edges.
            val step = if (random.nextBoolean()) projection.tileWidth / 2f else 1f
            val visible = Rectangle(
                random.nextInt(-300, 300) * step,
                -depth * projection.tileHeight / 2f - 50f,
                random.nextInt(1, 40) * step,
                100f
            )
            val drawn = (-400..800).filter { x ->
                IsoTerrainBounds.calculate(
                    projection = projection,
                    x = x,
                    y = depth - x,
                    textureWidth = 32,
                    textureHeight = 32,
                    result = Rectangle()
                ).overlaps(visible)
            }

            val columns = TerrainDepthCulling.visibleColumns(
                depth = depth,
                visibleLeft = visible.x,
                visibleRight = visible.x + visible.width,
                tileWidth = projection.tileWidth
            )

            assertTrue(columns.toList().containsAll(drawn), "seed $seed")
            assertTrue(columns.count() <= drawn.size + 2, "seed $seed")
        }
    }
}
