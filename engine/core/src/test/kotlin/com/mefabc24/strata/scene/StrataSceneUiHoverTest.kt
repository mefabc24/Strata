package com.mefabc24.strata.scene

import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.viewport.ScreenViewport
import com.mefabc24.strata.debug.DebugGridExtent
import com.mefabc24.strata.input.WorldInputBinding
import com.mefabc24.strata.input.WorldInputTrigger
import com.mefabc24.strata.terrain.TerrainId
import com.mefabc24.strata.testing.TestGdxEnvironment
import com.mefabc24.strata.testing.TestInputState
import com.mefabc24.strata.testing.defaultValue
import com.mefabc24.strata.testing.proxy
import com.mefabc24.strata.ui.StrataPanel
import com.mefabc24.strata.ui.StrataUi
import com.mefabc24.strata.ui.onHover
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Hover and placement previews while the pointer is over UI.
 *
 * The UI element under test covers the left half of the 800x600 window. Both
 * cursor positions project onto a tile of the world.
 */
class StrataSceneUiHoverTest {
    private enum class Terrain : TerrainId { GRASS }
    private object TestTile : Tile
    private class Building : Placeable {
        override val footprint = Footprint.square(1)
    }

    private lateinit var inputState: TestInputState
    private val scenes = mutableListOf<StrataScene>()

    @BeforeTest
    fun installTestEnvironment() {
        inputState = TestGdxEnvironment.install()
    }

    @AfterTest
    fun disposeScenes() = scenes.forEach(StrataScene::dispose)

    @Test
    fun `blocking panel suppresses hover and placement preview until the pointer leaves`() {
        val scene = scene()
        scene.createUi(Skin()) { stage.addActor(leftHalfPanel(this)) }

        scene.hoverWorld()
        assertNotNull(scene.view.hoveredTile)
        assertEquals(1, scene.placement.previews.size)

        scene.hoverUi()
        assertNull(scene.view.hoveredTile)
        assertNull(scene.view.hoveredGridPosition)
        assertTrue(scene.placement.previews.isEmpty())
        assertNull(scene.placement.currentDiagnostic)

        scene.hoverWorld()
        assertNotNull(scene.view.hoveredTile)
        assertEquals(1, scene.placement.previews.size)
    }

    @Test
    fun `panel visibility and blocking are evaluated at runtime`() {
        val scene = scene()
        lateinit var panel: StrataPanel
        scene.createUi(Skin()) {
            panel = leftHalfPanel(this)
            stage.addActor(panel)
        }

        scene.hoverUi()
        assertTrue(scene.placement.previews.isEmpty())

        panel.blocksInput = false
        scene.hoverUi()
        assertEquals(1, scene.placement.previews.size)

        panel.blocksInput = true
        panel.isVisible = false
        scene.hoverUi()
        assertEquals(1, scene.placement.previews.size)
    }

    @Test
    fun `decorative and hover-only elements keep the world hover`() {
        val scene = scene()
        scene.createUi(Skin()) {
            stage.addActor(leftHalf(Actor()).onHover(entered = {}, exited = {}))
        }

        scene.hoverUi()

        assertEquals(1, scene.placement.previews.size)
    }

    @Test
    fun `interactive elements block without a panel`() {
        val listeners = listOf(
            ClickListener(),
            object : InputListener() {
                override fun touchDown(
                    event: InputEvent, x: Float, y: Float, pointer: Int, button: Int
                ) = true
            }
        )
        for (listener in listeners) {
            val scene = scene()
            scene.createUi(Skin()) {
                stage.addActor(leftHalf(Actor()).apply { addListener(listener) })
            }

            scene.hoverUi()

            assertTrue(scene.placement.previews.isEmpty())
        }
    }

    @Test
    fun `a listener on the stage itself does not block the whole world`() {
        val scene = scene()
        scene.createUi(Skin()) {
            stage.addListener(object : InputListener() {
                override fun touchDown(
                    event: InputEvent, x: Float, y: Float, pointer: Int, button: Int
                ) = false
            })
        }

        scene.hoverWorld()

        assertEquals(1, scene.placement.previews.size)
    }

    @Test
    fun `screen ui and blocking overlays suppress the preview`() {
        val scene = scene()
        scene.screens.register("game") {
            world("world")
            ui(Skin()) { stage.addActor(leftHalfPanel(this)) }
        }
        scene.screens.register("pause") {}
        scene.screens.navigate("game")

        scene.hoverUi()
        assertTrue(scene.placement.previews.isEmpty())
        scene.hoverWorld()
        assertEquals(1, scene.placement.previews.size)

        scene.screens.showOverlay("pause", blocksInput = true)
        scene.hoverWorld()
        assertTrue(scene.placement.previews.isEmpty())

        scene.screens.dismissOverlay()
        scene.hoverWorld()
        assertEquals(1, scene.placement.previews.size)

        scene.screens.showOverlay("pause", blocksInput = false)
        scene.hoverWorld()
        assertEquals(1, scene.placement.previews.size)
    }

    @Test
    fun `debug ui suppresses the preview like game ui`() {
        val scene = scene()
        val ui = ui()
        ui.stage.addActor(leftHalfPanel(ui))
        // DebugRuntime registers its stage inside a multiplexer.
        scene.input.addDebugUiProcessor(
            com.badlogic.gdx.InputMultiplexer(ui.inputProcessor)
        )

        scene.hoverUi()
        assertTrue(scene.placement.previews.isEmpty())
        scene.hoverWorld()
        assertEquals(1, scene.placement.previews.size)
        ui.dispose()
    }

    @Test
    fun `a press owned by the ui keeps the world hover suspended until release`() {
        val scene = scene()
        scene.createUi(Skin()) { stage.addActor(leftHalfPanel(this)) }

        press(UI_X)
        scene.hoverWorld()
        assertTrue(scene.placement.previews.isEmpty())

        release(WORLD_X)
        scene.hoverWorld()
        assertEquals(1, scene.placement.previews.size)
    }

    @Test
    fun `a lost release does not suspend the world hover forever`() {
        val scene = scene()
        scene.createUi(Skin()) { stage.addActor(leftHalfPanel(this)) }
        press(UI_X)

        inputState.touched = false
        scene.hoverWorld()

        assertEquals(1, scene.placement.previews.size)
    }

    @Test
    fun `presses on empty panel space do not reach the world`() {
        val pressed = mutableListOf<TilePosition>()
        val scene = scene(
            WorldInputBinding.Tile(WorldInputTrigger.MouseDown(Input.Buttons.LEFT)) { x, y ->
                pressed += TilePosition(x, y)
                true
            }
        )
        lateinit var panel: StrataPanel
        scene.createUi(Skin()) {
            panel = leftHalfPanel(this)
            stage.addActor(panel)
        }

        press(UI_X)
        release(UI_X)
        assertTrue(pressed.isEmpty())

        panel.blocksInput = false
        press(UI_X)
        assertEquals(1, pressed.size)
    }

    @Test
    fun `world drags continue and finish over blocking ui`() {
        val events = mutableListOf<String>()
        val scene = scene(
            WorldInputBinding.Grid(WorldInputTrigger.MouseDrag(Input.Buttons.LEFT)) { _, _ ->
                events += "drag"
                true
            },
            WorldInputBinding.Grid(WorldInputTrigger.MouseUp(Input.Buttons.LEFT)) { _, _ ->
                events += "up"
                true
            }
        )
        scene.createUi(Skin()) { stage.addActor(leftHalfPanel(this)) }
        press(WORLD_X)
        scene.placement.previewAt(listOf(TilePosition(1, 1), TilePosition(2, 1)))

        scene.input.processor.touchDragged(UI_X, CENTER_Y, 0)
        scene.hoverUi()
        assertEquals(2, scene.placement.previews.size)
        release(UI_X)

        assertEquals(listOf("drag", "up"), events)
    }

    @Test
    fun `key bindings do not pick the world behind blocking ui`() {
        val events = mutableListOf<String>()
        val key = WorldInputTrigger.KeyDown(Input.Keys.P)
        val scene = scene(
            WorldInputBinding.Tile(key) { _, _ -> events.add("tile"); false },
            WorldInputBinding.Grid(key) { _, _ -> events.add("grid"); false },
            WorldInputBinding.NoPicking(key) { events.add("none"); false }
        )
        scene.createUi(Skin()) { stage.addActor(leftHalfPanel(this)) }

        scene.hoverUi()
        scene.input.processor.keyDown(Input.Keys.P)
        assertEquals(listOf("none"), events)

        events.clear()
        scene.hoverWorld()
        scene.input.processor.keyDown(Input.Keys.P)
        assertEquals(listOf("tile", "grid", "none"), events)
    }

    @Test
    fun `an unfinished path segment is dropped over ui and resumes afterwards`() {
        val scene = scene()
        scene.createUi(Skin()) { stage.addActor(leftHalfPanel(this)) }
        val path = scene.placement.path
        path.begin(TilePosition(0, 0))
        path.addWaypoint(TilePosition(2, 0))

        scene.hoverWorld()
        path.update(scene.view.hoveredGridPosition)
        assertTrue(path.positions.size > 3)

        scene.hoverUi()
        path.update(scene.view.hoveredGridPosition)
        assertTrue(path.active)
        assertEquals(3, path.positions.size)

        scene.hoverWorld()
        path.update(scene.view.hoveredGridPosition)
        assertTrue(path.positions.size > 3)
    }

    @Test
    fun `hovering ui changes neither placement selection nor availability`() {
        val scene = scene()
        scene.createUi(Skin()) { stage.addActor(leftHalfPanel(this)) }

        scene.hoverUi()

        assertTrue(scene.placement.enabled)
        assertNotNull(scene.placement.selectedPlaceable)
        assertTrue(scene.view.worldInputEnabled)
        assertFalse(scene.debug.visuals.grid.extent == DebugGridExtent.VISIBLE)
        assertNotNull(scene.placement.placeAt(TilePosition(1, 1)))
    }

    private fun scene(vararg bindings: WorldInputBinding) = StrataScene(
        terrainDirectory = "",
        objectDirectory = "",
        uiFactory = StrataUiFactory { _, _ -> ui() }
    ) {
        registrations {
            terrain { register(Terrain.GRASS, "com/badlogic/gdx/utils/lsans-15.png") }
        }
        controls { gameplay { this.bindings = bindings.toList() } }
        placement()
    }.also { scene ->
        scenes += scene
        scene.worlds.register("world", World(60, 60) { _, _ -> TestTile }) { Terrain.GRASS }
        scene.worlds.activate("world")
        scene.placement.selectedFactory = ::Building
    }

    private fun ui() = StrataUi(
        skin = Skin(),
        theme = com.mefabc24.strata.ui.StrataUiTheme(),
        stage = Stage(
            ScreenViewport(),
            proxy(Batch::class.java) { _, method, _ -> defaultValue(method.returnType) }
        )
    )

    private fun leftHalfPanel(ui: StrataUi) = leftHalf(ui.panel(styleName = null) {})

    private fun <A : Actor> leftHalf(actor: A): A = actor.apply {
        remove()
        setBounds(0f, 0f, 400f, 600f)
    }

    private fun StrataScene.hoverUi() = hover(UI_X)
    private fun StrataScene.hoverWorld() = hover(WORLD_X)

    private fun StrataScene.hover(x: Int) {
        inputState.x = x
        inputState.y = CENTER_Y
        update(0f)
    }

    private fun press(x: Int) {
        inputState.touched = true
        inputState.inputProcessor!!.touchDown(x, CENTER_Y, 0, Input.Buttons.LEFT)
    }

    private fun release(x: Int) {
        inputState.touched = false
        inputState.inputProcessor!!.touchUp(x, CENTER_Y, 0, Input.Buttons.LEFT)
    }

    private companion object {
        const val UI_X = 380
        const val WORLD_X = 420
        const val CENTER_Y = 300
    }
}
