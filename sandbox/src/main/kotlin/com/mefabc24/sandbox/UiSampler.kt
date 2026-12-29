package com.mefabc24.sandbox

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.Disposable
import com.mefabc24.strata.Strata
import com.mefabc24.strata.ui.PixelArt
import com.mefabc24.strata.ui.PixelNinePatchDrawable
import com.mefabc24.strata.ui.ScalableFont

/** A fixed-size comparison card over the normal Sandbox world. */
internal class UiSampler(strata: Strata) : Disposable {
    private val skin = Skin()
    private val ui = strata.createUi(skin)
    private val file = Gdx.files.internal("fonts/Roboto-Regular.ttf")
    private val heading = ScalableFont(file, 30)
    private val body = ScalableFont(file, 15)
    private val bitmap = FreeTypeFontGenerator(file).let { generator ->
        try {
            generator.generateFont(FreeTypeFontGenerator.FreeTypeFontParameter().apply { size = 15 })
        } finally {
            generator.dispose()
        }
    }
    private val mint = Color.valueOf("6DE4C2")
    private val frameTexture = texture(5) {
        setColor(Color.valueOf("0C1726"))
        fill()
        setColor(mint)
        fillRectangle(1, 1, 3, 3)
        setColor(Color.valueOf("15283B"))
        drawPixel(2, 2)
    }
    private val frame = PixelNinePatchDrawable(NinePatch(frameTexture, 2, 2, 2, 2))
    private val rule = PixelNinePatchDrawable(NinePatch(TextureRegion(frameTexture, 1, 1, 1, 1)))
    private val icons = PixelArt()
    private val crystal = texture(32) {
        for (y in 1..30) {
            val radius = if (y < 10) y + 3 else (30 - y) * 12 / 20
            for (x in 15 - radius..16 + radius) {
                val color = when {
                    y == 10 || x == 15 - radius || x == 16 + radius -> "276197"
                    x < 12 -> "B2FFF0"
                    x > 20 -> "238BBB"
                    y < 10 -> "FFFFFF"
                    else -> "52E2D3"
                }
                drawPixel(x, y, Color.rgba8888(Color.valueOf(color)))
            }
        }
    }
    private val title = text("Display study", heading)
    private val sample = "Illumination   llllllllllll   AV   0123456789"

    init {
        val card = Table().apply {
            background = frame
            pad(22f)
            defaults().left().spaceBottom(12f)
            add(text("STRATA    /    UI SAMPLER                          KEYS  1 - 6", body, mint))
            row()
            add(title)
            row()
            add(Image(rule)).height(1f).growX()
            row()
            add(text("Bitmap       $sample", bitmap))
            row()
            add(text("Scalable    $sample", body))
            row()
            add(Table().apply {
                for (size in listOf(16f, 20f, 24f, 32f, 43f, 64f)) {
                    add(Image(icons.drawable(TextureRegion(crystal)))).size(size).padRight(16f)
                }
            })
            row()
            val list = Table().apply {
                isTransform = true
                pad(10f)
                repeat(12) {
                    add(text("Row ${it + 1}     llllllllllll     Scroll to compare stems", body))
                        .padLeft(it * 0.7f).left().padBottom(8f)
                    row()
                }
            }
            add(ScrollPane(list).apply {
                setScrollingDisabled(true, false)
                setSmoothScrolling(false)
            }).height(88f).growX()
        }
        ui.stage.addActor(Table().apply {
            setFillParent(true)
            top().right()
            add(card).width(390f).pad(20f)
        })
        select(1)
    }

    fun handleKeys() {
        for (index in 0..5) {
            if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_1 + index)) select(index)
        }
    }

    fun select(index: Int) {
        val percent = 75 + 25 * index
        ui.scale = percent / 100f
        title.setText("Display study    $percent%")
    }

    override fun dispose() {
        skin.dispose()
        heading.dispose()
        body.dispose()
        bitmap.dispose()
        icons.dispose()
        crystal.dispose()
        frameTexture.dispose()
    }

    private fun text(value: String, font: BitmapFont, color: Color = Color.WHITE) =
        Label(value, Label.LabelStyle(font, color))

    private fun texture(size: Int, paint: Pixmap.() -> Unit): Texture {
        val pixmap = Pixmap(size, size, Pixmap.Format.RGBA8888)
        return try {
            Texture(pixmap.apply(paint))
        } finally {
            pixmap.dispose()
        }
    }
}
