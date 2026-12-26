package com.mefabc24.strata.render

import com.badlogic.gdx.graphics.OrthographicCamera
import com.mefabc24.strata.iso.IsoProjection
import com.mefabc24.strata.iso.TileGeometry
import com.mefabc24.strata.testing.RandomPriorities
import com.mefabc24.strata.testing.RandomVisuals
import com.mefabc24.strata.testing.RandomWorld
import com.mefabc24.strata.testing.SubmittedSprite
import com.mefabc24.strata.testing.TestGdxEnvironment
import com.mefabc24.strata.testing.randomCamera
import com.mefabc24.strata.testing.recordSprites
import com.mefabc24.strata.world.Tile
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A renderer reuses data between frames. Whatever changes in between, it has to
 * draw the same as a renderer that sees the world for the first time.
 */
class IsoWorldRendererInvalidationTest {

    private data object Rock : Tile

    private enum class Change {
        NOTHING,
        PLACE,
        REMOVE,
        RELOCATE,
        REPLACE,
        CHANGE_SPRITE,
        ADD_ENTITY,
        REMOVE_ENTITY,
        MOVE_ENTITIES,
        CHANGE_TERRAIN,
        CHANGE_OVERLAY,
        SWITCH_WORLD,
        MOVE_CAMERA
    }

    private val projection = IsoProjection(TileGeometry(width = 32f, height = 24f))

    @BeforeTest
    fun installTestEnvironment() {
        TestGdxEnvironment.install()
    }

    @Test
    fun `reused renderer draws like a new renderer after any change`() {
        var drawnSprites = 0
        for (seed in 0 until 6) {
            withRenderedWorlds(seed) {
                repeat(80) { step ->
                    val changes = List(random.nextInt(1, 4)) { Change.entries.random(random) }
                    changes.forEach(::apply)

                    val sprites = drawWithReusedRenderer()

                    assertEquals(drawWithNewRenderer(), sprites, "seed $seed, step $step: $changes")
                    drawnSprites += sprites.size
                }
            }
        }
        assertTrue(drawnSprites > 10_000)
    }

    @Test
    fun `replaced world is ordered again although its object version is equal`() {
        withRenderedWorlds(seed = 1) {
            val versions = scenes.map { it.world.objectVersion }
            assertEquals(1, versions.toSet().size)
            camera = OrthographicCamera(4_000f, 4_000f).apply { update() }

            repeat(4) {
                assertEquals(drawWithNewRenderer(), drawWithReusedRenderer())
                apply(Change.SWITCH_WORLD)
            }
        }
    }

    private fun withRenderedWorlds(seed: Int, test: RenderedWorlds.() -> Unit) {
        val worlds = RenderedWorlds(seed)
        try {
            worlds.test()
        } finally {
            worlds.dispose()
        }
    }

    private inner class RenderedWorlds(seed: Int) {
        val random = Random(seed)

        /** Two worlds of equal size with the same number of changes so far. */
        val scenes = List(2) { index ->
            RandomWorld(seed * 100 + index).apply {
                while (world.placedObjectCount < 20) placeBuilding()
                addWalkers(12)
                world.addOverlayLayer(OVERLAY)
            }
        }
        var camera = randomCamera(random, projection)

        private val visuals = RandomVisuals(seed)
        private val priorities = RandomPriorities(seed)
        private val reused = newRenderer()
        private var scene = scenes.first()

        fun apply(change: Change) {
            val world = scene.world
            val building = world.getObjects().randomOrNull(random)
            when (change) {
                Change.NOTHING -> Unit
                Change.PLACE -> scene.placeBuilding()
                Change.REMOVE -> building?.let(world::remove)
                Change.RELOCATE -> building?.let { world.relocate(it, scene.randomTile()) }
                Change.REPLACE -> building?.let {
                    world.remove(it)
                    world.place(it.placeable, it.x, it.y)
                }
                Change.CHANGE_SPRITE -> building?.let(visuals::change)
                Change.ADD_ENTITY -> scene.addWalkers(1)
                Change.REMOVE_ENTITY ->
                    world.getEntities().randomOrNull(random)?.let(world::removeEntity)
                Change.MOVE_ENTITIES ->
                    world.getEntities().forEach { it.teleport(scene.randomPosition()) }
                Change.CHANGE_TERRAIN -> world.terrain.setTile(
                    scene.randomTile(),
                    if (random.nextBoolean()) Rock else RandomWorld.Ground
                )
                Change.CHANGE_OVERLAY -> world.setOverlayTile(
                    OVERLAY,
                    scene.randomTile(),
                    Rock.takeIf { random.nextBoolean() }
                )
                Change.SWITCH_WORLD -> scene = scenes.first { it !== scene }
                Change.MOVE_CAMERA -> camera = randomCamera(random, projection)
            }
        }

        fun drawWithReusedRenderer(): List<SubmittedSprite> = draw(reused)

        fun drawWithNewRenderer(): List<SubmittedSprite> {
            val renderer = newRenderer()
            try {
                return draw(renderer)
            } finally {
                renderer.dispose()
            }
        }

        fun dispose() {
            reused.dispose()
            visuals.dispose()
        }

        private fun newRenderer() = IsoWorldRenderer(
            projection = projection,
            objectPriorityFor = priorities::of,
            entityPriorityFor = priorities::of
        )

        private fun draw(renderer: IsoWorldRenderer) = recordSprites {
            renderer.render(
                world = scene.world,
                camera = camera,
                textureFor = { tile, _ ->
                    if (tile === Rock) visuals.tallOverlay else visuals.ground
                },
                objectVisualFor = visuals::of,
                entityVisualFor = visuals::of
            )
        }
    }

    private companion object {
        const val OVERLAY = "decoration"
    }
}
