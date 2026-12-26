package com.mefabc24.strata.testing

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.math.Rectangle
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** World-space corners of one sprite as it was submitted for drawing. */
data class SubmittedSprite(
    val left: Float,
    val bottom: Float,
    val right: Float,
    val top: Float
) {
    constructor(bounds: Rectangle) : this(
        left = bounds.x,
        bottom = bounds.y,
        right = bounds.x + bounds.width,
        top = bounds.y + bounds.height
    )

    fun contains(x: Float, y: Float): Boolean =
        x in left..right && y in bottom..top
}

/**
 * Returns every sprite that sprite batches submit during [draw], in order.
 *
 * The sprites are read from the vertices sent to the installed headless GL, so
 * the result shows what is really drawn instead of what diagnostics report.
 */
fun recordSprites(draw: () -> Unit): List<SubmittedSprite> =
    recordSpriteVertices(draw) { vertices, first ->
        val opposite = first + FLOATS_PER_VERTEX * 2
        SubmittedSprite(
            left = vertices[first],
            bottom = vertices[first + 1],
            right = vertices[opposite],
            top = vertices[opposite + 1]
        )
    }

/** Returns the color of every submitted sprite like [recordSprites]. */
fun recordSpriteColors(draw: () -> Unit): List<Color> =
    recordSpriteVertices(draw) { vertices, first ->
        Color().also { Color.abgr8888ToColor(it, vertices[first + COLOR_OFFSET]) }
    }

private fun <T> recordSpriteVertices(
    draw: () -> Unit,
    read: (vertices: FloatArray, first: Int) -> T
): List<T> {
    val sprites = mutableListOf<T>()
    val original = Gdx.gl20
    var vertices = FloatArray(0)

    val recording = proxy(GL20::class.java) { _, method, arguments ->
        when (method.name) {
            "glBufferData" -> if (arguments!![0] == GL20.GL_ARRAY_BUFFER) {
                val data = (arguments[2] as ByteBuffer)
                    .duplicate()
                    .order(ByteOrder.nativeOrder())
                    .asFloatBuffer()
                vertices = FloatArray(data.remaining()).also(data::get)
            }

            "glDrawElements" -> {
                val count = (arguments!![1] as Int) / INDICES_PER_SPRITE
                for (sprite in 0 until count) {
                    sprites += read(vertices, sprite * FLOATS_PER_VERTEX * 4)
                }
            }
        }
        method.invoke(original, *arguments.orEmpty())
    }

    Gdx.gl = recording
    Gdx.gl20 = recording
    try {
        draw()
    } finally {
        Gdx.gl = original
        Gdx.gl20 = original
    }
    return sprites
}

private const val INDICES_PER_SPRITE = 6

/** Position, packed color and texture coordinates of `SpriteBatch`. */
private const val FLOATS_PER_VERTEX = 5
private const val COLOR_OFFSET = 2
