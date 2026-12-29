package com.mefabc24.strata.ui

import com.badlogic.gdx.graphics.Texture.TextureFilter.Nearest
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.utils.Disposable
import kotlin.math.max

/**
 * Shared icon sampler for full-window stages. Owns one lazy shader, never
 * textures. Dispose after the last drawable on the render thread.
 */
class PixelArt : Disposable {
    private val grid = PixelGrid()
    private var shader: ShaderProgram? = null
    private var disposed = false

    /** Borrow an unrotated, nearest-filtered region. Keep its texture and UVs valid. */
    fun drawable(region: TextureRegion): Drawable {
        check(!disposed)
        require(region.texture.minFilter == Nearest && region.texture.magFilter == Nearest)
        require(region.regionWidth > 0 && region.regionHeight > 0)
        return object : BaseDrawable() {
            init {
                minWidth = region.regionWidth.toFloat()
                minHeight = region.regionHeight.toFloat()
            }

            override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
                check(!disposed)
                if (width <= 0f || height <= 0f) return
                if (!grid.update(batch)) {
                    batch.draw(region, x, y, width, height)
                    return
                }
                val w = max(1f, pixelRound(width * grid.sx)).toInt()
                val h = max(1f, pixelRound(height * grid.sy)).toInt()
                val left = grid.x(x)
                val bottom = grid.y(y)
                if (w % region.regionWidth == 0 && h % region.regionHeight == 0) {
                    batch.draw(region, left, bottom, w / grid.sx, h / grid.sy)
                } else {
                    filtered(batch) {
                        batch.draw(region, left, bottom, w / grid.sx, h / grid.sy)
                    }
                }
            }
        }
    }

    /** Group consecutive icon draws under one shader, restoring the prior shader even on failure. */
    fun drawTogether(batch: Batch, draw: () -> Unit) = filtered(batch, draw)

    private inline fun filtered(batch: Batch, draw: () -> Unit) {
        check(!disposed)
        val sampler = shader ?: ShaderProgram(VERTEX, FRAGMENT).also {
            if (!it.isCompiled) {
                val log = it.log
                it.dispose()
                error(log)
            }
            shader = it
        }
        val previous = batch.shader
        if (previous === sampler) return draw()
        batch.shader = sampler
        try {
            draw()
        } finally {
            batch.shader = previous
        }
    }

    override fun dispose() {
        shader?.dispose()
        shader = null
        disposed = true
    }

    private companion object {
        const val VERTEX = """
            attribute vec4 a_position;
            attribute vec4 a_color;
            attribute vec2 a_texCoord0;
            uniform mat4 u_projTrans;
            varying vec4 tint;
            varying vec2 uv;
            void main() {
                tint = a_color;
                tint.a *= 255.0 / 254.0;
                uv = a_texCoord0;
                gl_Position = u_projTrans * a_position;
            }
        """

        // Aligned outer edges put the complete pixel footprint inside the region.
        // Sample strictly inside it (even at atlas edges), accumulating in
        // premultiplied space before returning straight alpha to SpriteBatch.
        const val FRAGMENT = """
            #ifdef GL_ES
            #extension GL_OES_standard_derivatives : enable
            precision highp float;
            #endif
            varying vec4 tint;
            varying vec2 uv;
            uniform sampler2D u_texture;
            void main() {
                vec2 dx = dFdx(uv);
                vec2 dy = dFdy(uv);
                vec4 sum = vec4(0.0);
                for (int i = 0; i < 4; i++) {
                    for (int j = 0; j < 4; j++) {
                        vec2 offset = (vec2(float(i), float(j)) - 1.5) * 0.25;
                        vec4 c = texture2D(u_texture, uv + dx * offset.x + dy * offset.y);
                        sum += vec4(c.rgb * c.a, c.a);
                    }
                }
                gl_FragColor = tint * vec4(sum.rgb / max(sum.a, 0.00001), sum.a / 16.0);
            }
        """
    }
}
