package com.mefabc24.strata.render

import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.math.Rectangle
import com.mefabc24.strata.iso.IsoProjection
import com.mefabc24.strata.iso.TileGeometry
import com.mefabc24.strata.render.entity.IsoEntityBounds
import com.mefabc24.strata.render.`object`.IsoObjectBounds
import com.mefabc24.strata.render.order.TerrainCell
import com.mefabc24.strata.render.order.WorldEntityPrimitive
import com.mefabc24.strata.render.order.WorldObjectPrimitive
import com.mefabc24.strata.render.order.WorldRenderPlan
import com.mefabc24.strata.render.order.WorldRenderPrimitive
import com.mefabc24.strata.render.preview.PlacementPreview
import com.mefabc24.strata.render.terrain.IsoTerrainBounds
import com.mefabc24.strata.testing.RandomVisuals
import com.mefabc24.strata.testing.RandomWorld
import com.mefabc24.strata.testing.SubmittedSprite
import com.mefabc24.strata.testing.TestGdxEnvironment
import com.mefabc24.strata.testing.recordSprites
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.Tile
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Checks the sprites that really reach the graphics card, and their order. */
class IsoWorldRendererOrderTest {

    private data object Decoration : Tile

    private val projection = IsoProjection(TileGeometry(width = 32f, height = 24f))

    @BeforeTest
    fun installTestEnvironment() {
        TestGdxEnvironment.install()
    }

    @Test
    fun `every camera draws exactly the visible part of the complete order`() {
        for (seed in 0 until 12) {
            withScene(seed) {
                repeat(25) { frame ->
                    val camera = randomCamera()

                    assertEquals(
                        visibleTerrain(camera) + visibleContent(camera),
                        recordSprites { render(camera) },
                        "seed $seed, frame $frame"
                    )
                }
            }
        }
    }

    @Test
    fun `automatic and unknown terrain heights draw the same visible terrain`() {
        withScene(seed = 1) {
            repeat(25) { frame ->
                val camera = randomCamera()

                assertEquals(
                    recordSprites { render(camera, maxTerrainSpriteHeight = 48f) },
                    recordSprites { render(camera) },
                    "frame $frame"
                )
            }
        }
    }

    @Test
    fun `collecting diagnostics does not change the drawn sprites`() {
        for (seed in 0 until 4) {
            withScene(seed) {
                repeat(10) { frame ->
                    val camera = randomCamera()
                    val expected = recordSprites { render(camera) }

                    diagnostics = true
                    val actual = recordSprites { render(camera) }
                    val snapshot = requireNotNull(renderer.debugSnapshot)
                    diagnostics = false

                    assertEquals(expected, actual, "seed $seed, frame $frame")
                    assertEquals(expected.size, snapshot.items.count { it.drawn } + overlaysDrawn)
                }
            }
        }
    }

    @Test
    fun `sprite reaching into the view is drawn although its footprint is outside`() {
        withScene(seed = 0, buildings = 0, walkers = 0) {
            val tower = requireNotNull(
                scene.world.place(RandomWorld.Building(Footprint.square(1)), 10, 10)
            )
            val bounds = boundsOf(tower)
            val camera = OrthographicCamera(4f, 4f).apply {
                position.set(bounds.x + bounds.width / 2f, bounds.y + bounds.height, 0f)
                update()
            }
            val footprintTop = projection.tileToWorld(10, 10).y
            assertTrue(bounds.y + bounds.height - 2f > footprintTop)

            assertEquals(
                listOf(SubmittedSprite(bounds)),
                recordSprites { render(camera) }.minus(visibleTerrain(camera).toSet())
            )
        }
    }

    @Test
    fun `placement previews are submitted after the whole world`() {
        withScene(seed = 2) {
            val previews = listOf(PlacedObject(RandomWorld.Building(Footprint.square(1)), 0, 0))
            val camera = overview()

            val sprites = recordSprites {
                render(camera, previews = previews.map { PlacementPreview(it, valid = true) })
            }

            assertEquals(
                visibleTerrain(camera) + visibleContent(camera) +
                    previews.map { SubmittedSprite(boundsOf(it)) },
                sprites
            )
        }
    }

    @Test
    fun `overlay pass repeats the visible content without terrain`() {
        withScene(seed = 3) {
            repeat(10) {
                val camera = randomCamera()
                render(camera)

                val sprites = recordSprites {
                    renderer.renderWorldOverlay(
                        camera = camera,
                        objectVisualFor = visuals::of,
                        entityVisualFor = visuals::of,
                        previews = emptyList(),
                        entityPreviews = emptyList(),
                        animationTime = 0f
                    )
                }

                assertEquals(visibleContent(camera), sprites)
            }
        }
    }

    private fun withScene(
        seed: Int,
        buildings: Int = 25,
        walkers: Int = 20,
        test: RenderedScene.() -> Unit
    ) {
        val scene = RenderedScene(seed, buildings, walkers)
        try {
            scene.test()
        } finally {
            scene.dispose()
        }
    }

    private inner class RenderedScene(seed: Int, buildings: Int, walkers: Int) {
        val scene = RandomWorld(seed)
        val visuals = RandomVisuals(seed)
        var diagnostics = false
        val renderer = IsoWorldRenderer(projection, collectDebugSnapshot = { diagnostics })
        private val cameras = Random(seed)

        val overlaysDrawn: Int
            get() = renderer.stats.overlayTerrainDrawn

        init {
            scene.placeBuildings(buildings)
            scene.addWalkers(walkers)
            scene.world.addOverlayLayer("decoration")
            repeat(30) {
                scene.world.setOverlayTile("decoration", scene.randomTile(), Decoration)
            }
        }

        fun render(
            camera: OrthographicCamera,
            maxTerrainSpriteHeight: Float = Float.POSITIVE_INFINITY,
            previews: List<PlacementPreview> = emptyList()
        ) = renderer.render(
            world = scene.world,
            camera = camera,
            textureFor = { tile, _ -> textureOf(tile) },
            objectVisualFor = visuals::of,
            entityVisualFor = visuals::of,
            previews = previews,
            maxTerrainSpriteHeight = maxTerrainSpriteHeight
        )

        /** Any viewport size, position and zoom, including views past the edge. */
        fun randomCamera(): OrthographicCamera {
            val target = projection.tileToWorld(
                x = cameras.nextFloat() * 18f - 2f,
                y = cameras.nextFloat() * 18f - 2f
            )
            return OrthographicCamera(
                cameras.nextInt(20, 600).toFloat(),
                cameras.nextInt(20, 400).toFloat()
            ).apply {
                position.set(target, 0f)
                zoom = 0.2f + cameras.nextFloat() * 1.8f
                update()
            }
        }

        fun overview() = OrthographicCamera(4_000f, 4_000f).apply { update() }

        fun visibleTerrain(camera: OrthographicCamera): List<SubmittedSprite> {
            val world = scene.world
            return (0..world.width + world.height - 2).flatMap { depth ->
                (0 until world.width)
                    .filter { depth - it in 0 until world.height }
                    .flatMap { x ->
                        val y = depth - x
                        listOfNotNull(
                            world.getTile(x, y),
                            world.getOverlayTile("decoration", x, y)
                        ).map { tile ->
                            IsoTerrainBounds.calculate(
                                projection, x, y, textureOf(tile), Rectangle()
                            )
                        }
                    }
            }.visibleIn(camera)
        }

        /** The complete order without culling, filtered by brute force. */
        fun visibleContent(camera: OrthographicCamera): List<SubmittedSprite> =
            WorldRenderPlan.create(scene.world, projection)
                .mapNotNull(::boundsOf)
                .visibleIn(camera)

        fun boundsOf(placed: PlacedObject): Rectangle =
            IsoObjectBounds.calculate(projection, placed, visuals.of(placed), Rectangle())

        private fun boundsOf(item: WorldRenderPrimitive): Rectangle? = when (item) {
            is TerrainCell -> null
            is WorldObjectPrimitive -> boundsOf(item.placedObject)
            is WorldEntityPrimitive -> IsoEntityBounds.calculate(
                projection, item.worldEntity, visuals.of(item.worldEntity), Rectangle()
            )
        }

        private fun textureOf(tile: Tile) =
            if (tile === Decoration) visuals.tallOverlay else visuals.ground

        private fun List<Rectangle>.visibleIn(camera: OrthographicCamera): List<SubmittedSprite> {
            val width = camera.viewportWidth * camera.zoom
            val height = camera.viewportHeight * camera.zoom
            val visibleArea = Rectangle(
                camera.position.x - width / 2f,
                camera.position.y - height / 2f,
                width,
                height
            )
            return filter(visibleArea::overlaps).map(::SubmittedSprite)
        }

        fun dispose() {
            renderer.dispose()
            visuals.dispose()
        }
    }
}
