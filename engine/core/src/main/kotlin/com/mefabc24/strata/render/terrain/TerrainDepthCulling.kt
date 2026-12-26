package com.mefabc24.strata.render.terrain

import kotlin.math.ceil
import kotlin.math.floor

/**
 * Calculates conservative ranges of terrain cells that may be visible.
 *
 * The ranges never miss a visible cell. They can contain a few cells just
 * outside the view, so the exact sprite bounds still have to be tested.
 */
internal object TerrainDepthCulling {

    /** Returns the depth rows (`x + y`) that may be visible. */
    fun visibleDepths(
        visibleBottom: Float,
        visibleTop: Float,
        tileHeight: Float,
        logicalTileHeight: Float,
        maxSpriteHeight: Float,
        maxDepth: Int
    ): IntRange {
        require(maxDepth >= 0)
        require(tileHeight > 0f && tileHeight.isFinite())
        require(logicalTileHeight >= tileHeight && logicalTileHeight.isFinite())
        require(maxSpriteHeight > 0f && !maxSpriteHeight.isNaN())

        val halfTileHeight = tileHeight / 2f
        val visualOverhang = maxOf(
            0f,
            maxSpriteHeight - logicalTileHeight
        )

        val firstDepth = floor(
            (-logicalTileHeight - visibleTop) /
                    halfTileHeight
        ).toInt().coerceIn(0, maxDepth + 1)

        val lastDepth = if (visualOverhang.isInfinite()) {
            maxDepth
        } else {
            ceil(
                (visualOverhang - visibleBottom) /
                        halfTileHeight
            ).toInt().coerceIn(-1, maxDepth)
        }

        return firstDepth..lastDepth
    }

    /**
     * Returns the tile x coordinates that may be visible within the depth row
     * [depth]. The range can exceed the world.
     *
     * Terrain sprites are always one tile wide, so textures do not matter.
     */
    fun visibleColumns(
        depth: Int,
        visibleLeft: Float,
        visibleRight: Float,
        tileWidth: Float
    ): IntRange {
        require(tileWidth > 0f && tileWidth.isFinite())

        // Within a row, x moves a tile by its full width: x - y = 2x - depth.
        val halfTileWidth = tileWidth / 2f

        val first = floor((visibleLeft / halfTileWidth - 1f + depth) / 2f)
        val last = ceil((visibleRight / halfTileWidth + 1f + depth) / 2f)

        return first.toInt()..last.toInt()
    }
}
