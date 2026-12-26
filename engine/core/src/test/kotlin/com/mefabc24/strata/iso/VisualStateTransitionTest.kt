package com.mefabc24.strata.iso

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector3
import com.mefabc24.strata.render.`object`.ObjectRegistry
import com.mefabc24.strata.render.preview.PlacementPreview
import com.mefabc24.strata.render.sprite.AlphaMask
import com.mefabc24.strata.render.sprite.VisualStateId
import com.mefabc24.strata.testing.SubmittedSprite
import com.mefabc24.strata.testing.TestGdxEnvironment
import com.mefabc24.strata.testing.recordSprites
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.World
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** Changing the state of a placed object that uses per-state sprite settings. */
class VisualStateTransitionTest {
    private enum class Stage : VisualStateId { HUT, TOWER }

    private class Building(var stage: Stage) : Placeable {
        override val footprint = Footprint.square(2)
    }

    private object Ground : Tile

    private lateinit var texture: Texture
    private lateinit var registry: ObjectRegistry
    private lateinit var view: IsoWorldView
    private val world = World(20, 20) { _, _ -> Ground }
    private val building = Building(Stage.HUT)
    private val placed = checkNotNull(world.place(building, 8, 8))

    @BeforeTest
    fun createView() {
        TestGdxEnvironment.install()
        val pixmap = Pixmap(32, 32, Pixmap.Format.RGBA8888)
        texture = Texture(pixmap)
        pixmap.dispose()
        registry = ObjectRegistry(
            directory = "",
            queueTexture = {},
            regionFor = { TextureRegion(texture) },
            loadAlphaMask = { opaqueMask() }
        ).apply {
            registerStateful<Building>(
                stateFor = { _, building -> building.stage },
                configure = { width = 64f; height = 32f }
            ) {
                state(Stage.HUT) { sprite("hut.png") }
                state(Stage.TOWER, settings = { height = 300f; offsetX = 10f; offsetY = -20f }) {
                    sprite("tower.png")
                }
            }
            prepare()
        }
        view = IsoWorldView(
            world = world,
            textureFor = { _, _ -> null },
            resolvedObjectVisualFor = registry::resolve
        )
    }

    @AfterTest
    fun disposeView() {
        view.dispose()
        texture.dispose()
    }

    @Test
    fun `a state change updates drawing bounds and picking of the same object`() {
        val hut = checkNotNull(view.objectSpriteBounds(placed))
        assertEquals(listOf(SubmittedSprite(hut)), recordSprites { view.render() })
        val aboveHut = hut.x + hut.width / 2f to hut.y + 200f
        assertNull(pickAt(aboveHut))

        building.stage = Stage.TOWER

        val tower = checkNotNull(view.objectSpriteBounds(placed))
        assertEquals(
            Rectangle(hut.x + 10f, hut.y - 20f, 64f, 300f),
            tower
        )
        assertEquals(listOf(SubmittedSprite(tower)), recordSprites { view.render() })
        assertSame(placed, pickAt(aboveHut))

        building.stage = Stage.HUT
        assertEquals(hut, view.objectSpriteBounds(placed))
        assertNull(pickAt(aboveHut))
    }

    @Test
    fun `a state change keeps the object its tiles and the render plan`() {
        view.render()
        val tiles = placed.occupiedTiles()
        val version = world.objectVersion

        building.stage = Stage.TOWER
        view.render()

        assertEquals(0, view.renderStats.staticPlanUpdates)
        assertEquals(version, world.objectVersion)
        assertEquals(tiles, placed.occupiedTiles())
        assertSame(placed, world.getObjectAt(9, 9))
        assertEquals(8 to 8, placed.x to placed.y)
    }

    @Test
    fun `visual overhang keeps an object visible while its footprint is outside the view`() {
        val hut = checkNotNull(view.objectSpriteBounds(placed))
        val halfViewHeight = view.camera.viewportHeight * view.camera.zoom / 2f
        view.camera.position.y = hut.y + hut.height + halfViewHeight + 50f
        view.camera.update()

        view.render()
        assertEquals(0, view.renderStats.objectsDrawn)

        building.stage = Stage.TOWER
        view.render()
        assertEquals(1, view.renderStats.objectsDrawn)
    }

    @Test
    fun `placement previews use the settings of the previewed state`() {
        world.remove(placed)
        val preview = PlacedObject(Building(Stage.TOWER), 8, 8)

        val drawn = recordSprites {
            view.render(listOf(PlacementPreview(preview, valid = true)))
        }

        building.stage = Stage.TOWER
        assertEquals(
            listOf(SubmittedSprite(checkNotNull(view.objectSpriteBounds(placed)))),
            drawn
        )
    }

    private fun pickAt(point: Pair<Float, Float>): PlacedObject? {
        val screen = view.camera.project(
            Vector3(point.first, point.second, 0f)
        )
        return view.pickObject(
            screen.x,
            Gdx.graphics.height - screen.y
        )
    }

    private fun opaqueMask(): AlphaMask {
        val pixmap = Pixmap(32, 32, Pixmap.Format.RGBA8888)
        pixmap.setColor(1f, 1f, 1f, 1f)
        pixmap.fill()
        return AlphaMask.fromPixmap(pixmap).also { pixmap.dispose() }
    }
}
