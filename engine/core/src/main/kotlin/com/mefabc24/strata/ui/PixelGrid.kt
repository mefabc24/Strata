package com.mefabc24.strata.ui

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.math.Matrix4
import kotlin.math.floor

// Compensate for float projection error at exact half pixels, e.g. 1.4999999.
internal fun pixelRound(value: Float): Float = floor(value + 0.5001f)

/** Maps batch coordinates to the full-window framebuffer used by Strata stages. */
internal class PixelGrid {
    private val combined = Matrix4()
    var sx = 1f
        private set
    var sy = 1f
        private set
    private var tx = 0f
    private var ty = 0f

    // Rotation, reflection and perspective do not preserve upright pixel rectangles.
    fun update(batch: Batch): Boolean {
        val m = combined.set(batch.projectionMatrix).mul(batch.transformMatrix).values
        val w = Gdx.graphics.backBufferWidth * 0.5f
        val h = Gdx.graphics.backBufferHeight * 0.5f
        sx = w * m[Matrix4.M00]
        sy = h * m[Matrix4.M11]
        tx = w * (1f + m[Matrix4.M03])
        ty = h * (1f + m[Matrix4.M13])
        return sx > 0f && sy > 0f && m[Matrix4.M10] == 0f && m[Matrix4.M01] == 0f &&
            m[Matrix4.M30] == 0f && m[Matrix4.M31] == 0f && m[Matrix4.M33] == 1f
    }

    fun x(value: Float) = (pixelRound(value * sx + tx) - tx) / sx
    fun y(value: Float) = (pixelRound(value * sy + ty) - ty) / sy
}
