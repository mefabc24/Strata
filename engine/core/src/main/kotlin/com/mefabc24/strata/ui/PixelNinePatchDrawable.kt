package com.mefabc24.strata.ui

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * A snapshot of an unscaled, nearest-filtered nine-patch for full-window stages.
 * Padding and minimum size remain logical. The caller retains the texture.
 * A center-only patch works as a pixel-aligned separator.
 */
class PixelNinePatchDrawable(source: NinePatch) : BaseDrawable() {
    private val grid = PixelGrid()
    private val original = NinePatch(source)
    private val frame = NinePatch(source)

    init {
        minWidth = source.totalWidth
        minHeight = source.totalHeight
        leftWidth = source.padLeft
        rightWidth = source.padRight
        topHeight = source.padTop
        bottomHeight = source.padBottom
    }

    override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        if (!grid.update(batch)) {
            original.draw(batch, x, y, width, height)
            return
        }
        val w = max(1f, pixelRound(width * grid.sx))
        val h = max(1f, pixelRound(height * grid.sy))
        val left = original.leftWidth
        val right = original.rightWidth
        val top = original.topHeight
        val bottom = original.bottomHeight
        frame.leftWidth = border(left, right, w, grid.sx)
        frame.rightWidth = border(right, left, w, grid.sx)
        frame.bottomHeight = border(bottom, top, h, grid.sy)
        frame.topHeight = border(top, bottom, h, grid.sy)
        frame.draw(batch, grid.x(x), grid.y(y), w / grid.sx, h / grid.sy)
    }

    // Collapse opposite edges proportionally before they can overlap.
    private fun border(size: Float, opposite: Float, available: Float, scale: Float): Float {
        if (size == 0f) return 0f
        val pixels = size * max(1f, pixelRound(scale))
        return min(pixels, floor(available * size / (size + opposite))) / scale
    }
}
