package com.mefabc24.strata.iso

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.utils.viewport.ScreenViewport
import com.mefabc24.strata.camera.CameraSettings
import com.mefabc24.strata.camera.ViewportMode
import com.mefabc24.strata.render.entity.EntityVisual
import com.mefabc24.strata.render.`object`.ObjectVisual
import com.mefabc24.strata.testing.TestGdxEnvironment
import com.mefabc24.strata.testing.TestInputState
import com.mefabc24.strata.testing.defaultValue
import com.mefabc24.strata.testing.proxy
import com.mefabc24.strata.world.Entity
import com.mefabc24.strata.world.EntityPosition
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.FootprintOrigin
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.TileOffset
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class IsoWorldViewProjectionTest {
    private object Ground : Tile
    private object Walker : Entity
    private class Building(override val footprint: Footprint) : Placeable

    private lateinit var inputState: TestInputState
    private val world = World(30, 30) { _, _ -> Ground }
    private val views = mutableListOf<IsoWorldView>()
    private var windowWidth = 800
    private var windowHeight = 600

    @BeforeTest
    fun installTestEnvironment() {
        inputState = TestGdxEnvironment.install()
        val fixedSize = Gdx.graphics
        Gdx.graphics = proxy(Graphics::class.java) { _, method, arguments ->
            when (method.name) {
                "getWidth", "getBackBufferWidth" -> windowWidth
                "getHeight", "getBackBufferHeight" -> windowHeight
                else -> method.invoke(fixedSize, *arguments.orEmpty())
            }
        }
    }

    @AfterTest
    fun disposeViews() = views.forEach(IsoWorldView::dispose)

    @Test
    fun `screen and world projections are inverse for every camera and window`() {
        for (mode in ViewportMode.entries) {
            val view = view(mode)
            forEachCamera(view) {
                for ((x, y) in listOf(0f to 0f, 400f to 300f, 799f to 10f, -50f to 900f)) {
                    val screen = view.worldToScreen(view.screenToWorld(x, y))
                    assertNear(Vector2(x, y), screen)
                }
            }
        }
    }

    @Test
    fun `projected tile centers are picked as the same tile`() {
        val view = view()
        forEachCamera(view) {
            for (position in listOf(TilePosition(0, 0), TilePosition(14, 15), TilePosition(29, 3))) {
                val screen = view.worldToScreen(view.tileCenterWorld(position))
                assertEquals(position, view.pickGrid(screen.x, screen.y))
                assertEquals(position, view.pickTile(screen.x, screen.y))
            }
        }
    }

    @Test
    fun `hover follows projected tiles inside and outside the world`() {
        val view = view()
        for (position in listOf(TilePosition(15, 14), TilePosition(-2, 5))) {
            view.camera.position.set(view.tileCenterWorld(position), 0f)
            view.camera.update()
            val screen = view.worldToScreen(view.tileCenterWorld(position))
            inputState.x = screen.x.toInt()
            inputState.y = screen.y.toInt()

            // The camera may be clamped again, so compare with a direct pick.
            view.update(0f)

            val picked = view.pickGrid(inputState.x.toFloat(), inputState.y.toFloat())
            assertEquals(picked, view.hoveredGridPosition)
            assertEquals(picked.takeIf { world.getTile(it) != null }, view.hoveredTile)
        }
    }

    @Test
    fun `object centers ignore the footprint origin`() {
        val view = view()
        val expected = view.tileToWorld(6.5f, 6f)

        for (origin in FootprintOrigin.entries) {
            val footprint = Footprint.rectangle(3, 2, origin)
            val placed = PlacedObject(
                Building(footprint),
                x = 5 + footprint.origin.x,
                y = 5 + footprint.origin.y
            )
            assertNear(expected, view.objectCenterWorld(placed))
        }
    }

    @Test
    fun `irregular footprints use the center of their bounding rectangle`() {
        val placed = PlacedObject(
            Building(
                Footprint.custom(
                    TileOffset(0, 0), TileOffset(-2, 0), TileOffset(0, 1)
                )
            ),
            x = 10,
            y = 10
        )

        val view = view()
        assertNear(view.tileToWorld(9.5f, 11f), view.objectCenterWorld(placed))
    }

    @Test
    fun `entities project to their continuous position`() {
        val view = view()
        val entity = world.addEntity(Walker, EntityPosition(4.25f, 7.75f))

        assertNear(view.tileToWorld(4.25f, 7.75f), view.entityWorld(entity))
        entity.teleport(EntityPosition.centerOf(TilePosition(3, 3)))
        assertNear(view.tileCenterWorld(TilePosition(3, 3)), view.entityWorld(entity))
    }

    @Test
    fun `results are written into the supplied instance`() {
        val view = view()
        val placed = PlacedObject(Building(Footprint.square(1)), 1, 1)
        val entity = world.addEntity(Walker, EntityPosition(1f, 1f))
        val point = Vector2()
        val bounds = Rectangle()

        assertSame(point, view.tileToWorld(1f, 2f, point))
        assertSame(point, view.tileCenterWorld(TilePosition(1, 2), point))
        assertSame(point, view.objectCenterWorld(placed, point))
        assertSame(point, view.entityWorld(entity, point))
        assertSame(point, view.screenToWorld(10f, 20f, point))
        assertSame(point, view.worldToScreen(point, point))
        assertNear(Vector2(10f, 20f), point)
        assertSame(bounds, view.objectSpriteBounds(placed, bounds))
        assertEquals(view.objectSpriteBounds(placed), bounds)
        assertSame(bounds, view.entitySpriteBounds(entity, bounds))
        assertEquals(view.entitySpriteBounds(entity), bounds)
    }

    @Test
    fun `missing visuals leave the supplied bounds unchanged`() {
        val view = IsoWorldView(world, textureFor = { _, _ -> null }).also(views::add)
        val bounds = Rectangle(1f, 2f, 3f, 4f)

        assertNull(
            view.objectSpriteBounds(PlacedObject(Building(Footprint.square(1)), 1, 1), bounds)
        )
        assertEquals(Rectangle(1f, 2f, 3f, 4f), bounds)
    }

    @Test
    fun `screen positions place stage actors at the projected point`() {
        val view = view()
        val stage = Stage(
            ScreenViewport(),
            proxy(Batch::class.java) { _, method, _ -> defaultValue(method.returnType) }
        )
        stage.viewport.update(windowWidth, windowHeight, true)

        val lower = view.worldToScreen(view.tileCenterWorld(TilePosition(20, 20)))
        val upper = view.worldToScreen(view.tileCenterWorld(TilePosition(5, 5)))
        assertTrue(upper.y < lower.y, "Screen Y grows downwards.")

        val onStage = stage.screenToStageCoordinates(Vector2(upper))
        assertNear(Vector2(upper.x, windowHeight - upper.y), onStage)
        stage.dispose()
    }

    @Test
    fun `projecting to the screen does not fail while minimized`() {
        val view = view()
        windowWidth = 0
        windowHeight = 0
        view.resize(0, 0)

        val screen = view.worldToScreen(view.tileCenterWorld(TilePosition(3, 3)))

        assertTrue(screen.x.isFinite() && screen.y.isFinite())
    }

    /** Runs [check] after moving, zooming and resizing. */
    private fun forEachCamera(view: IsoWorldView, check: () -> Unit) {
        check()
        view.camera.position.add(130f, -75f, 0f)
        view.camera.update()
        check()
        view.camera.zoom *= 0.4f
        view.camera.update()
        check()
        windowWidth = 1024
        windowHeight = 500
        view.resize(windowWidth, windowHeight)
        check()
        windowWidth = 800
        windowHeight = 600
        view.resize(windowWidth, windowHeight)
        check()
    }

    private fun view(mode: ViewportMode = ViewportMode.FIXED_HEIGHT) = IsoWorldView(
        world = world,
        textureFor = { _, _ -> null },
        objectVisualFor = { ObjectVisual(TextureRegion(), width = 20f, height = 30f) },
        entityVisualFor = { EntityVisual(TextureRegion(), width = 10f, height = 12f) },
        cameraSettings = CameraSettings().apply { viewportMode = mode }
    ).also(views::add)

    private fun assertNear(expected: Vector2, actual: Vector2) =
        assertTrue(expected.epsilonEquals(actual, 0.1f), "Expected $expected but was $actual")
}
