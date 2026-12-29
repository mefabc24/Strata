# High-resolution UI

Each [Strata UI](UI.md) starts at scale 1. Set `ui.scale` on the render thread
before drawing. The setting is independent for each screen, overlay and standalone
UI. To share a preference, apply it on first activation and update retained UIs
when the preference changes. Keep the desktop backend in logical HiDPI mode.

| Quantity | Meaning |
| --- | --- |
| `Gdx.graphics.width`, `height` | Logical window and input dimensions |
| `backBufferWidth`, `backBufferHeight` | Physical framebuffer dimensions |
| `ui.scale` | Logical window units per stage unit, a positive finite factor |
| `ui.physicalScaleX`, `ui.physicalScaleY` | Scale times framebuffer dimension divided by window dimension on each axis. Falls back to the configured scale for zero dimensions |
| `Gdx.graphics.density` | Backend estimate of physical pixel density relative to the libGDX reference density |
| `DesktopContentScale.current()` | GLFW's OS content scale for the current desktop window, or null when unavailable |

For a 1280 × 720 window at 125%, the stage measures 1024 × 576. On a
2560 × 1440 framebuffer the physical factor is 2.5. A 16-unit font then uses
40-pixel glyphs. Scene2D still handles projection, input, layout and scissors.
Pass unscaled screen coordinates to picking and `stage.screenToStageCoordinates`.
Manually positioned actors need repositioning when the stage size changes.
The world camera and developer UI have separate viewports.

## Build a skin

Use the Gradle dependencies in [Getting Started](Getting-Started.md).
The following desktop example takes two game-owned regions and a font file.
The frame needs a stretchable center and two texels on each edge. Call
`createHudSkin` once after graphics initialization. Supply the returned skin
to a screen's `ui(skin) { configureHud(this, savedScale) }` block.

```kotlin
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.mefabc24.strata.desktop.DesktopContentScale
import com.mefabc24.strata.ui.PixelArt
import com.mefabc24.strata.ui.PixelNinePatchDrawable
import com.mefabc24.strata.ui.ScalableFont
import com.mefabc24.strata.ui.StrataUi

fun createHudSkin(frame: TextureRegion, icon: TextureRegion): Skin {
    val font = ScalableFont(
        Gdx.files.internal("fonts/Body.ttf"), logicalSize = 16,
        characters = (FreeTypeFontGenerator.DEFAULT_CHARS + "½→–—").toSet().joinToString("")
    )
    val icons = PixelArt()
    val panel = PixelNinePatchDrawable(NinePatch(frame, 2, 2, 2, 2))
    return Skin().apply {
        add("body", font, BitmapFont::class.java)
        add("icons", icons)
        add("badge", icons.drawable(icon), Drawable::class.java)
        add("default", Label.LabelStyle(font, Color.WHITE).apply { background = panel })
    }
}

fun configureHud(ui: StrataUi, savedScale: Float?) {
    val graphics = Gdx.graphics
    val ratio = graphics.backBufferHeight.toFloat() / graphics.height.coerceAtLeast(1)
    val os = DesktopContentScale.current()
    ui.scale = savedScale ?: if (os != null && ratio > 0f) os.y / ratio else 1f
    ui.label("Inventory")
}
```

The example chooses an initial physical size using the vertical OS factor.
Dividing by the framebuffer ratio avoids counting HiDPI twice. A saved
preference wins. Strata leaves the default at 1 on every monitor. Query again
on the desktop application thread after moving the window if your game tracks
the OS setting. Platforms can report a neutral value even when no richer
information is available. Keep the desktop query in desktop code.

## Text and lifetime

Use a distinct `ScalableFont` for each face, weight and logical size. Use static
font files with the desired features and glyphs. FreeType exposes traditional
kerning when present. Scene2D uses BMP characters and does not provide complex
script shaping, GPOS-only kerning or selection of variable font axes. The
default uses medium auto-hinting, gamma 1.8, kerning and nearest sampling.
Override `characters`, `hinting`, `kerning` and `gamma` as needed.

The logical atlas supplies stable advances, line height, baseline and wrapping.
Each draw uses the current projection, batch transform and label font scale.
Strata snaps each glyph origin in framebuffer space, retaining the generated
dimensions. Ordinary labels, wrapped text, buttons and hidden actors keep their
styles and layouts. Use `font.newFontCache()` for manual caching. Constructing a
plain `BitmapFontCache` or drawing raw regions bypasses the physical glyphs.

The font owns its logical atlas and an LRU cache of `cachedSizes` additional
sizes (default 3). The first draw at a new rounded pixel height generates all
configured characters synchronously. Resizing at an unchanged factor reuses the
pages. Keep the file readable. Set the cache large enough for the simultaneously
visible sizes of a shared font to avoid repeated eviction. Prefer changing scale
at settings changes over animating it. Larger alphabets and sizes cost more
memory and generation time. Each generator is disposed after use.

Dispose the example skin once in `disposeGame()`. It owns the font and sampler
because they were registered directly. Styles alone do not dispose their font.
Dispose borrowed atlas textures separately after all their users. Use the render
thread for resource creation and disposal. Existing `.fnt` files and ordinary
`BitmapFont` styles keep their original rendering behavior.

## Frames and icons

- Use an unscaled, nearest-filtered `NinePatch`. Set padding and tint before
  constructing `PixelNinePatchDrawable`. The drawable snapshots the patch,
  retains logical padding and rounds physical pixels per border texel to at
  least one. Opposite borders shrink to fit very small rectangles. A center-only
  `PixelNinePatchDrawable(NinePatch(region))` works for a separator.
- Use `icons.drawable(region)` in an Image or button style. Supply unrotated
  regions with nearest minification and magnification, no mipmaps and straight
  alpha. Whole enlargement uses the existing batch. Other sizes average 16
  samples inside each destination pixel, weighting color by alpha. Strong
  reductions can still lose detail. Consider dedicated art for tiny icons.
- For consecutive icons from one sampler, call
  `icons.drawTogether(batch) { badge.draw(batch, x, y, 24f, 24f) }` around
  the entire loop inside a drawing batch. Retrieve the sampler and badge with
  `skin.get("icons", PixelArt::class.java)` and `skin.getDrawable("badge")`.
  The sampler temporarily replaces the shader and restores it even on failure.
  Interleaving individual filtered icons with other actors incurs extra flushes.
  Batch tint and alpha apply. Custom shader effects are suspended while filtering.

These helpers target axis-aligned, full-window Strata stages, including translated
groups and scroll panes. Use uniform scaling for undistorted glyphs. Rotation,
reflection and perspective fall back to ordinary drawing. Custom sub-viewports,
offscreen buffers and shaders that move vertices need their own mapping.
The icon shader requires fragment derivatives and high precision. Scene2D's
usual scissor rounding still applies.

## Migration

1. Update all Strata dependencies together as in [Getting Started](Getting-Started.md).
   Remove duplicate native dependencies if your desktop build added them manually.
2. Replace viewport casts and reciprocal units-per-pixel assignments with
   `ui.scale = factor`. Keep your own allowed values, fit policy and saved settings.
3. Replace selected bitmap entries in your skin with scalable fonts under the
   same `BitmapFont` keys. Check licensed source files, coverage, weights,
   numerals, kerning pairs and wrapping. Existing label scales remain usable.
4. Wrap frame patches and switch icon styles to a shared sampler. Keep world
   texture filters unchanged. Verify overlays, clipping, pointer targets and
   hidden screens at the scales you support.

Run the [Sandbox comparison](../sandbox/ASSETS.md) to see both font paths.
With a graphics context available, `./gradlew :sandbox:uiRenderingCheck` runs
the native glyph and icon checks separately from the headless test suite.
