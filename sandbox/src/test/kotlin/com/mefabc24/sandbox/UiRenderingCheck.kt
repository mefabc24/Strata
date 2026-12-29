package com.mefabc24.sandbox

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.mefabc24.strata.ui.PixelArt
import com.mefabc24.strata.ui.ScalableFont
import kotlin.math.abs
import kotlin.math.round
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Opt-in because it tests real FreeType pages and framebuffer samples. */
fun main() {
    Lwjgl3Application(object : ApplicationAdapter() {
        override fun create() {
            checkLabel()
            checkAtlas()
            Gdx.app.exit()
        }
    }, Lwjgl3ApplicationConfiguration().apply {
        setInitialVisible(false)
        disableAudio(true)
        setWindowedMode(640, 480)
    })
}

private class RecordingBatch : SpriteBatch() {
    lateinit var page: Texture
    var glyphs = 0
    var scale = 1f
    private val translation = Matrix4().setToTranslation(2.35f, 4.7f, 0f)

    fun project(factor: Float) {
        glyphs = 0
        scale = factor
        projectionMatrix = Matrix4().setToOrtho2D(
            0f, 0f, Gdx.graphics.backBufferWidth / scale, Gdx.graphics.backBufferHeight / scale
        )
        transformMatrix = translation
    }

    override fun draw(texture: Texture, v: FloatArray, offset: Int, count: Int) {
        page = texture
        assertTrue(texture.textureObjectHandle != 0)
        for (i in offset until offset + count step 20) {
            glyphs++
            val x = (v[i] + 2.35f) * scale
            val y = (v[i + 1] + 4.7f) * scale
            assertEquals(round(x), x, 0.001f)
            assertEquals(round(y), y, 0.001f)
            assertEquals(abs(v[i + 13] - v[i + 3]) * texture.width, (v[i + 10] - v[i]) * scale, 0.001f)
            assertEquals(abs(v[i + 9] - v[i + 4]) * texture.height, (v[i + 6] - v[i + 1]) * scale, 0.001f)
        }
        super.draw(texture, v, offset, count)
    }
}

private fun checkLabel() {
    val font = ScalableFont(Gdx.files.internal("fonts/Roboto-Regular.ttf"), 16, cachedSizes = 1)
    val batch = RecordingBatch()
    val style = Label.LabelStyle(font, Color.WHITE)
    val label = Label("llllll\nllllll", style).apply {
        setFontScale(0.8f)
        setPosition(9.2f, 5.3f)
        setWrap(true)
        setSize(75f, 50f)
    }
    val height = label.prefHeight
    fun render(scale: Float): Texture {
        batch.project(scale)
        batch.begin()
        label.draw(batch, 0.8f)
        batch.end()
        assertEquals(12, batch.glyphs)
        assertEquals(height, label.prefHeight)
        assertEquals(0.8f, label.fontScaleX)
        return batch.page
    }
    val logical = font.region.texture
    val last: Texture
    try {
        assertSame(logical, render(1.25f))
        val first = render(1.5f)
        assertNotSame(logical, first)
        assertSame(first, render(1.501f))
        label.isVisible = false
        batch.project(1.75f)
        batch.begin()
        Label("AV", style).draw(batch, 1f)
        batch.end()
        assertEquals(0, first.textureObjectHandle)
        label.isVisible = true
        assertNotSame(first, render(1.5f))
        for (step in 3..8) render(step / 4f)
        last = batch.page
    } finally {
        batch.dispose()
        font.dispose()
    }
    assertEquals(0, logical.textureObjectHandle)
    assertEquals(0, last.textureObjectHandle)
}

private fun checkAtlas() {
    val pixmap = Pixmap(10, 10, Pixmap.Format.RGBA8888)
    pixmap.setColor(Color.RED)
    pixmap.fill()
    pixmap.setColor(Color.GREEN)
    pixmap.fillRectangle(1, 1, 8, 8)
    val texture = Texture(pixmap)
    pixmap.dispose()
    val icons = PixelArt()
    val drawable = icons.drawable(TextureRegion(texture, 1, 1, 8, 8))
    val batch = SpriteBatch()
    val custom = SpriteBatch.createDefaultShader()
    try {
        batch.projectionMatrix = Matrix4().setToOrtho2D(
            0f, 0f, Gdx.graphics.backBufferWidth.toFloat(), Gdx.graphics.backBufferHeight.toFloat()
        )
        batch.shader = custom
        batch.begin()
        assertFailsWith<IllegalStateException> {
            icons.drawTogether(batch) { error("interrupted") }
        }
        assertSame(custom, batch.shader)
        for (size in listOf(3, 5, 8, 11, 16, 23)) {
            drawable.draw(batch, 4.1f, 5.3f, size.toFloat(), size.toFloat())
            assertSame(custom, batch.shader)
            batch.flush()
            val image = Pixmap.createFromFrameBuffer(4, 5, size, size)
            try {
                for (x in 0 until size) for (y in 0 until size) {
                    assertEquals(0x00ff00, image.getPixel(x, y) ushr 8)
                }
            } finally {
                image.dispose()
            }
        }
        batch.end()
    } finally {
        icons.dispose()
        batch.dispose()
        custom.dispose()
        texture.dispose()
    }
}
