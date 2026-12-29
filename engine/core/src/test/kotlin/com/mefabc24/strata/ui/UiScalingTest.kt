package com.mefabc24.strata.ui

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.utils.viewport.ScreenViewport
import com.mefabc24.strata.testing.TestGdxEnvironment
import com.mefabc24.strata.testing.defaultValue
import com.mefabc24.strata.testing.proxy
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class UiScalingTest {
    private val projection = Matrix4()
    private val transform = Matrix4()
    private var vertices = floatArrayOf()
    private val batch = proxy(Batch::class.java) { _, method, args ->
        when (method.name) {
            "getTransformMatrix" -> transform
            "getProjectionMatrix" -> projection
            "getColor" -> Color.WHITE
            "draw" -> {
                vertices = (args!![1] as FloatArray).copyOf(args[3] as Int)
                null
            }
            else -> defaultValue(method.returnType)
        }
    }

    @BeforeTest
    fun install() {
        TestGdxEnvironment.install()
    }

    @Test
    fun scalesAreIndependentAndTrackMonitorChangesWithoutChangingInputUnits() {
        var ratio = 1f
        Gdx.graphics = proxy(Graphics::class.java) { _, method, _ ->
            when (method.name) {
                "getWidth" -> 800
                "getHeight" -> 600
                "getBackBufferWidth" -> (800 * ratio).toInt()
                "getBackBufferHeight" -> (600 * ratio).toInt()
                "getDensity" -> 0.63f
                else -> defaultValue(method.returnType)
            }
        }
        val skin = Skin()
        val ui = StrataUi(skin, StrataUiTheme(), Stage(ScreenViewport(), batch))
        val second = StrataUi(skin, StrataUiTheme(), Stage(ScreenViewport(), batch))
        val bitmap = BitmapFont()
        try {
            val label = Label("Hello", Label.LabelStyle(bitmap, Color.WHITE))
            label.setBounds(90f, 90f, 30f, 30f)
            ui.stage.addActor(label)
            for (scale in listOf(0.75f, 1f, 1.25f, 1.37f, 1.5f, 1.75f, 2f)) {
                ui.scale = scale
                assertEquals(1f, second.scale)
                assertEquals(800f / scale, ui.stage.width, 0.001f)
                for (factor in listOf(1f, 1.5f, 2f)) {
                    ratio = factor
                    assertEquals(scale * ratio, ui.physicalScaleX, 0.0001f)
                    assertEquals(scale * ratio, ui.physicalScaleY, 0.0001f)
                    val point = ui.stage.screenToStageCoordinates(Vector2(100 * scale, 600 - 100 * scale))
                    assertSame(label, ui.stage.hit(point.x, point.y, true))
                    val clip = Rectangle()
                    ui.stage.calculateScissors(Rectangle(4f, 10f, 20f, 30f), clip)
                    assertEquals(4 * scale, clip.x, 0.001f)
                    assertEquals(10 * scale, clip.y, 0.001f)
                    assertEquals(20 * scale, clip.width, 0.001f)
                    assertEquals(30 * scale, clip.height, 0.001f)
                }
            }
            ui.resize(1024, 800)
            assertEquals(512f, ui.stage.width)
            assertSame(bitmap, label.style.font)
            assertTrue(bitmap.usesIntegerPositions())
            for (invalid in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
                assertFailsWith<IllegalArgumentException> { ui.scale = invalid }
            }
        } finally {
            ui.dispose()
            second.dispose()
            bitmap.dispose()
            skin.dispose()
        }
    }

    @Test
    fun fontSizeRoundsOnlyAfterCombiningScales() {
        assertEquals(28, glyphPixels(15, physicalScale(1.25f, 800, 1200)))
        assertEquals(38, glyphPixels(15, physicalScale(1.25f, 800, 1600)))
        assertEquals(1, glyphPixels(1, 0.25f))
        assertEquals(1.5f, physicalScale(1.5f, 0, 0))
    }

    @Test
    fun bordersAndSeparatorSnapAfterFractionalParentTranslation() {
        val texture = Texture(5, 5, Pixmap.Format.RGBA8888)
        try {
            val source = NinePatch(texture, 2, 2, 2, 2)
            source.setPadding(7f, 6f, 5f, 4f)
            val frame = PixelNinePatchDrawable(source)
            val line = PixelNinePatchDrawable(NinePatch(texture))
            transform.setToTranslation(2.31f, -3.72f, 0f)
            for (scale in listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)) {
                projection.setToOrtho2D(0f, 0f, 800 / scale, 600 / scale)
                frame.draw(batch, 11.37f, 23.8f, 37f, 29f)
                val xs = coordinates(0, 2.31f, scale)
                val ys = coordinates(1, -3.72f, scale)
                val expected = if (scale >= 1.5f) 4 else 2
                for (edges in listOf(xs, ys)) {
                    assertEquals(4, edges.size)
                    assertEquals(expected, edges[1] - edges[0])
                    assertEquals(expected, edges[3] - edges[2])
                }
                line.draw(batch, 11.37f, 23.8f, 37f, 1f)
                val edges = coordinates(1, -3.72f, scale)
                assertEquals(expected / 2, edges.last() - edges.first())
                frame.draw(batch, 0f, 0f, 1f, 1f)
                for (i in vertices.indices step 20) {
                    assertTrue(vertices[i + 10] >= vertices[i])
                    assertTrue(vertices[i + 6] >= vertices[i + 1])
                }
            }
            assertEquals(7f, frame.leftWidth)
            assertEquals(2f, source.leftWidth)
        } finally {
            texture.dispose()
        }
    }

    private fun coordinates(axis: Int, translation: Float, scale: Float) =
        (axis until vertices.size step 5).map {
            val pixel = (vertices[it] + translation) * scale
            assertEquals(kotlin.math.round(pixel), pixel, 0.001f)
            kotlin.math.round(pixel).toInt()
        }.distinct().sorted()
}
