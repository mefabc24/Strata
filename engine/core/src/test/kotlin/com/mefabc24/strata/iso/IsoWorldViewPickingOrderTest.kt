package com.mefabc24.strata.iso

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.math.Vector2
import com.mefabc24.strata.render.RenderingSettings
import com.mefabc24.strata.testing.RandomVisuals
import com.mefabc24.strata.testing.RandomWorld
import com.mefabc24.strata.testing.SubmittedSprite
import com.mefabc24.strata.testing.TestGdxEnvironment
import com.mefabc24.strata.testing.recordSprites
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.WorldEntity
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Checks sprite picking against the sprites that are really drawn. */
class IsoWorldViewPickingOrderTest {

    @BeforeTest
    fun installTestEnvironment() {
        TestGdxEnvironment.install()
    }

    @Test
    fun `picking returns the topmost drawn sprite`() {
        var overlaps = 0

        for (seed in 0 until 10) {
            withView(seed) {
                repeat(4) {
                    changeWorld()
                    // Picks happen before the frame, like input in a running game.
                    val picks = List(60) { pick() }
                    val sprites = recordSprites(view::render)

                    for (pick in picks) {
                        val hit = sprites.filter { it.contains(pick.worldX, pick.worldY) }
                        val topObject = hit.mapNotNull(objectsBySprite()::get).lastOrNull()
                        val topEntity = hit.mapNotNull(entitiesBySprite()::get).lastOrNull()

                        assertSame(topObject, pick.placed, "seed $seed")
                        assertSame(topEntity, pick.entity, "seed $seed")
                        if (hit.size > 1) overlaps++
                    }
                }
            }
        }

        assertTrue(overlaps > 1_000, "Only $overlaps picks hit overlapping sprites.")
    }

    @Test
    fun `picking diagnostics choose the topmost of both kinds`() {
        for (seed in 0 until 6) {
            withView(seed) {
                val sprites = recordSprites(view::render)
                val objects = objectsBySprite()
                val entities = entitiesBySprite()

                repeat(80) {
                    val (screenX, screenY) = randomScreenPosition()
                    val point = view.screenToWorld(screenX, screenY)
                    val top = sprites.lastOrNull {
                        it.contains(point.x, point.y) && (it in objects || it in entities)
                    }

                    when (val picked = view.pickingDebugSnapshot(screenX, screenY).picked) {
                        is PickedTarget.Object ->
                            assertSame(objects[assertNotNull(top)], picked.placedObject)
                        is PickedTarget.Entity ->
                            assertSame(entities[assertNotNull(top)], picked.worldEntity)
                        is PickedTarget.Tile, null -> assertEquals(null, top)
                    }
                }
            }
        }
    }

    private class Pick(
        val worldX: Float,
        val worldY: Float,
        val placed: PlacedObject?,
        val entity: WorldEntity?
    )

    private fun withView(seed: Int, test: ViewedScene.() -> Unit) {
        val scene = ViewedScene(seed)
        try {
            scene.test()
        } finally {
            scene.view.dispose()
            scene.visuals.dispose()
        }
    }

    private class ViewedScene(seed: Int) {
        val scene = RandomWorld(seed)
        val visuals = RandomVisuals(seed)
        val view = IsoWorldView(
            world = scene.world,
            textureFor = { _, _ -> null },
            objectVisualFor = visuals::of,
            entityVisualFor = visuals::of,
            renderingSettings = RenderingSettings(TileGeometry(width = 32f, height = 24f))
        )

        init {
            scene.placeBuildings(25)
            scene.addWalkers(20)
        }

        fun changeWorld() {
            val world = scene.world
            scene.placeBuilding()
            world.relocate(world.getObjects().random(scene.random), scene.randomTile())
            world.remove(world.getObjects().random(scene.random))
            world.getEntities().forEach { it.teleport(scene.randomPosition()) }
            world.removeEntity(world.getEntities().random(scene.random))
            scene.addWalkers(1)
        }

        /** A position on some object or entity, or occasionally anywhere. */
        fun randomScreenPosition(): Pair<Float, Float> {
            val random = scene.random
            val world = scene.world
            val bounds = when (random.nextInt(8)) {
                0 -> return random.nextFloat() * 800f to random.nextFloat() * 600f
                in 1..3 -> view.entitySpriteBounds(world.getEntities().random(random))
                else -> view.objectSpriteBounds(world.getObjects().random(random))
            }
            requireNotNull(bounds)
            val screen = view.worldToScreen(
                Vector2(
                    bounds.x + random.nextFloat() * bounds.width,
                    bounds.y + random.nextFloat() * bounds.height
                )
            )
            return screen.x to Gdx.graphics.height - screen.y
        }

        fun pick(): Pick {
            val (screenX, screenY) = randomScreenPosition()
            val point = view.screenToWorld(screenX, screenY)
            return Pick(
                worldX = point.x,
                worldY = point.y,
                placed = view.pickObject(screenX, screenY, ObjectPickingMode.SPRITE_ALPHA),
                entity = view.pickEntity(screenX, screenY, EntityPickingMode.SPRITE_ALPHA)
            )
        }

        fun objectsBySprite(): Map<SubmittedSprite, PlacedObject> =
            scene.world.getObjects().associateBy {
                SubmittedSprite(requireNotNull(view.objectSpriteBounds(it)))
            }

        fun entitiesBySprite(): Map<SubmittedSprite, WorldEntity> =
            scene.world.getEntities().associateBy {
                SubmittedSprite(requireNotNull(view.entitySpriteBounds(it)))
            }
    }
}
