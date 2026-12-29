package com.mefabc24.strata.ui

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.BitmapFontCache
import com.badlogic.gdx.graphics.g2d.GlyphLayout
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.FreeTypeFontParameter
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.Hinting
import com.badlogic.gdx.utils.FloatArray as FloatList

/**
 * A Scene2D font with stable logical metrics and hinted, pixel-sized glyphs.
 * Create, use and dispose on the render thread. Keep [source] readable for
 * lazy generation. Share this instance across styles and full-window stages.
 *
 * The logical atlas and up to [cachedSizes] additional physical sizes are retained.
 * Use [newFontCache] for custom text. The raw data and regions describe the logical font.
 */
class ScalableFont private constructor(
    private val source: FileHandle,
    val logicalSize: Int,
    private val settings: Settings,
    private val cachedSizes: Int,
    private val logical: BitmapFont
) : BitmapFont(logical.data, logical.regions, false) {

    constructor(
        source: FileHandle,
        logicalSize: Int,
        characters: String = FreeTypeFontGenerator.DEFAULT_CHARS,
        hinting: Hinting = Hinting.AutoMedium,
        kerning: Boolean = true,
        gamma: Float = 1.8f,
        cachedSizes: Int = 3
    ) : this(source, logicalSize, Settings(characters, hinting, kerning, gamma), cachedSizes)

    private constructor(source: FileHandle, size: Int, settings: Settings, capacity: Int) :
        this(source, size, settings, capacity, settings.generate(source, size.also {
            require(it > 0 && capacity > 0)
        }))

    private class Settings(
        val coverage: String,
        val hint: Hinting,
        val kern: Boolean,
        val contrast: Float
    ) {
        init {
            require(coverage.isNotEmpty() && contrast.isFinite() && contrast > 0f)
        }

        fun generate(file: FileHandle, pixels: Int, layout: Boolean = true): BitmapFont {
            val generator = FreeTypeFontGenerator(file)
            try {
                return generator.generateFont(FreeTypeFontParameter().apply {
                    size = pixels
                    characters = coverage
                    hinting = hint
                    kerning = layout && kern
                    gamma = contrast
                })
            } finally {
                generator.dispose()
            }
        }
    }

    private val variants = LinkedHashMap<Int, BitmapFont>(4, 0.75f, true)
    private var disposed = false

    internal fun raster(batch: Batch, pixels: Int): BitmapFont {
        check(!disposed)
        if (pixels == logicalSize) return logical
        variants[pixels]?.let { return it }
        // The batch can still reference a page we are about to release.
        batch.flush()
        val font = settings.generate(source, pixels, layout = false)
        if (variants.size >= cachedSizes) {
            variants.remove(variants.keys.first())!!.dispose()
        }
        variants[pixels] = font
        return font
    }

    override fun newFontCache(): BitmapFontCache = PhysicalFontCache(this)

    override fun dispose() {
        if (disposed) return
        disposed = true
        logical.dispose()
        variants.values.forEach { it.dispose() }
        variants.clear()
    }
}

internal fun glyphPixels(size: Int, scale: Float) =
    pixelRound(size * scale).toInt().coerceAtLeast(1)

/**
 * Scene2D keeps layout, wrapping, markup, tint and translation in its normal cache.
 * Never mutate those vertices or retain UVs from an evictable atlas. At submission
 * recover each logical pen position and baseline, then apply the hinted bearings.
 */
private class PhysicalFontCache(private val face: ScalableFont) : BitmapFontCache(face, false) {
    private val grid = PixelGrid()
    private val offsets = IntArray(pageCount)
    private val scales = FloatList()
    private val quad = FloatArray(20)

    override fun clear() {
        super.clear()
        scales.clear()
    }

    override fun addText(layout: GlyphLayout, x: Float, y: Float) {
        // Label temporarily changes the data scale only while populating the cache.
        if (layout.runs.size > 0) scales.add(face.scaleX, face.scaleY)
        super.addText(layout, x, y)
    }

    override fun draw(batch: Batch) = draw(batch, 0, Int.MAX_VALUE)

    override fun draw(batch: Batch, start: Int, end: Int) {
        if (!grid.update(batch)) {
            if (start == 0 && end == Int.MAX_VALUE) super.draw(batch)
            else super.draw(batch, start, end)
            return
        }
        offsets.fill(0)
        var index = 0
        for (i in 0 until layouts.size) {
            val scaleX = scales[i * 2]
            val scaleY = scales[i * 2 + 1]
            val raster = face.raster(batch, glyphPixels(face.logicalSize, grid.sy * scaleY))
            val unitY = 1f / grid.sy
            val unitX = unitY * scaleX / scaleY
            val base = (face.data.ascent + face.data.capHeight) / face.scaleY
            val physicalBase = (raster.data.ascent + raster.data.capHeight) / raster.scaleY
            val runs = layouts[i].runs
            for (r in 0 until runs.size) {
                val glyphs = runs[r].glyphs
                for (j in 0 until glyphs.size) {
                    if (index >= end) return
                    val g = glyphs[j]
                    val offset = offsets[g.page]
                    offsets[g.page] += 20
                    if (index++ < start) continue
                    val p = raster.data.getGlyph(g.id.toChar()) ?: raster.data.missingGlyph ?: continue
                    if (p.height == 0) continue
                    val v = getVertices(g.page)
                    val pen = v[offset] - g.xoffset * scaleX
                    val baseline = v[offset + 1] - (g.yoffset + base) * scaleY
                    val x = grid.x(pen + p.xoffset * unitX)
                    val y = grid.y(baseline + (p.yoffset + physicalBase) * unitY)
                    val right = x + p.width * unitX
                    val top = y + p.height * unitY
                    val color = v[offset + 2]
                    vertex(0, x, y, color, p.u, p.v)
                    vertex(5, x, top, color, p.u, p.v2)
                    vertex(10, right, top, color, p.u2, p.v2)
                    vertex(15, right, y, color, p.u2, p.v)
                    batch.draw(raster.regions[p.page].texture, quad, 0, 20)
                }
            }
        }
    }

    private fun vertex(i: Int, x: Float, y: Float, color: Float, u: Float, v: Float) {
        quad[i] = x
        quad[i + 1] = y
        quad[i + 2] = color
        quad[i + 3] = u
        quad[i + 4] = v
    }
}
