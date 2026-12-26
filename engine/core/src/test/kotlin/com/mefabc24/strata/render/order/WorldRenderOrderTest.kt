package com.mefabc24.strata.render.order

import com.mefabc24.strata.iso.IsoProjection
import com.mefabc24.strata.iso.TileGeometry
import com.mefabc24.strata.testing.RandomPriorities
import com.mefabc24.strata.testing.RandomWorld
import com.mefabc24.strata.world.EntityPosition
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.TileOffset
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import com.mefabc24.strata.world.WorldEntity
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Checks render plans for seeded random worlds against the ordering rules. */
class WorldRenderOrderTest {

    private val projection = IsoProjection(TileGeometry(width = 32f, height = 24f))

    @Test
    fun `random worlds follow the reference order`() {
        for (seed in 0 until 300) {
            val scene = RandomWorld(seed)
            scene.placeBuildings(count = seed % 5 * 10)
            scene.addWalkers(count = seed % 4 * 10)

            assertEquals(
                ReferenceRenderOrder.of(scene.world, projection),
                WorldRenderPlan.create(scene.world, projection),
                "seed $seed"
            )
        }
    }

    @Test
    fun `narrow worlds follow the reference order`() {
        for (seed in 0 until 60) {
            val scene = if (seed % 2 == 0) {
                RandomWorld(seed, width = 3, height = 40)
            } else {
                RandomWorld(seed, width = 40, height = 3)
            }
            scene.placeBuildings(count = 20)
            scene.addWalkers(count = 15)

            assertEquals(
                ReferenceRenderOrder.of(scene.world, projection),
                WorldRenderPlan.create(scene.world, projection),
                "seed $seed"
            )
        }
    }

    @Test
    fun `entities moving through a reused object order follow the reference order`() {
        for (seed in 0 until 20) {
            val scene = RandomWorld(seed)
            scene.placeBuildings(count = 30)
            val walkers = scene.addWalkers(count = 12)
            val staticPlan = WorldRenderPlan.prepareStatic(scene.world, projection)

            repeat(25) { step ->
                walkers.forEach { it.wander(scene) }

                assertEquals(
                    ReferenceRenderOrder.of(scene.world, projection),
                    WorldRenderPlan.withEntities(staticPlan, scene.world, projection),
                    "seed $seed, step $step"
                )
            }
        }
    }

    @Test
    fun `entity walking around a building is covered only while behind it`() {
        for (footprint in listOf(
            Footprint.square(1),
            Footprint.square(3),
            Footprint.rectangle(1, 4),
            Footprint.rectangle(4, 1)
        )) {
            val scene = RandomWorld(seed = 0)
            val world = scene.world
            requireNotNull(world.place(RandomWorld.Building(footprint), 5, 5))
            val entity = world.addEntity(RandomWorld.Walker, EntityPosition(4.5f, 4.5f))
            val staticPlan = WorldRenderPlan.prepareStatic(world, projection)
            val building = staticPlan.orderedItems
                .filterIsInstance<WorldObjectPrimitive>().single().sortVolume

            for (position in pathAround(building)) {
                entity.teleport(position)
                val (x, y) = position
                val items = WorldRenderPlan.withEntities(staticPlan, world, projection)
                    .filterIsInstance<PrioritizedWorldRenderPrimitive>()
                val entityFirst = items.first() is WorldEntityPrimitive

                if (x < building.maxX && y < building.maxY) {
                    assertTrue(entityFirst, "$footprint must cover the entity at $position")
                }
                if (x > building.minX && y > building.minY) {
                    assertTrue(!entityFirst, "Entity at $position must cover $footprint")
                }
            }
        }
    }

    @Test
    fun `crossing entities are ordered by depth at every step`() {
        val scene = RandomWorld(seed = 0)
        val approaching = scene.world.addEntity(RandomWorld.Walker, EntityPosition(2f, 2f))
        val receding = scene.world.addEntity(RandomWorld.Walker, EntityPosition(6f, 6f))
        val staticPlan = WorldRenderPlan.prepareStatic(scene.world, projection)

        for (step in 0..40) {
            approaching.teleport(EntityPosition(2f + step * 0.1f, 2f + step * 0.1f))
            receding.teleport(EntityPosition(6f - step * 0.1f, 6f - step * 0.1f))

            val order = WorldRenderPlan.withEntities(staticPlan, scene.world, projection)
                .filterIsInstance<WorldEntityPrimitive>()
                .map(WorldEntityPrimitive::worldEntity)
            val approachingDepth = approaching.position.x + approaching.position.y
            val recedingDepth = receding.position.x + receding.position.y

            if (approachingDepth != recedingDepth) {
                val expected = listOf(approaching, receding)
                assertEquals(
                    if (approachingDepth < recedingDepth) expected else expected.reversed(),
                    order,
                    "step $step"
                )
            }
        }
    }

    @Test
    fun `repeated placement relocation and removal keep every relationship`() {
        for (seed in 0 until 40) {
            val scene = RandomWorld(seed)
            scene.placeBuildings(count = 15)
            var staticPlan = WorldRenderPlan.prepareStatic(scene.world, projection)

            repeat(40) { step ->
                repeat(1 + scene.random.nextInt(3)) { scene.changeBuildings() }
                staticPlan = WorldRenderPlan.updateStatic(
                    previous = staticPlan,
                    world = scene.world,
                    projection = projection
                )

                assertValidPlan(scene.world, staticPlan.orderedItems, "seed $seed, step $step")
            }
        }
    }

    @Test
    fun `irregular footprints keep every relationship in a repeatable order`() {
        for (seed in 0 until 150) {
            val scene = RandomWorld(seed, footprints = RandomWorld.IRREGULAR)
            scene.placeBuildings(count = 10 + seed % 40)
            scene.addWalkers(count = seed % 20)

            val plan = WorldRenderPlan.create(scene.world, projection)

            assertValidPlan(scene.world, plan, "seed $seed")
            assertEquals(plan, WorldRenderPlan.create(scene.world, projection), "seed $seed")
        }
    }

    @Test
    fun `cyclic footprints keep every object in a repeatable order`() {
        // Each object is definitely behind the next one, and the last behind the first.
        val cycle = listOf(
            listOf(TilePosition(5, 2), TilePosition(5, 3)),
            listOf(TilePosition(2, 4), TilePosition(5, 4)),
            listOf(TilePosition(0, 5), TilePosition(3, 5)),
            listOf(TilePosition(4, 3), TilePosition(4, 6))
        )

        for (first in cycle.indices) {
            val scene = RandomWorld(seed = 0)
            val placed = cycle.indices
                .map { cycle[(first + it) % cycle.size] }
                .associateBy { tiles -> scene.world.placeOn(tiles) }

            val plan = WorldRenderPlan.create(scene.world, projection)
            val visuals = plan.filterIsInstance<WorldObjectPrimitive>()

            assertComplete(scene.world, plan, "first $first")
            // The cycle is cut once, before the object that is furthest back.
            assertEquals(cycle, visuals.map { placed[it.placedObject] }, "first $first")
        }
    }

    @Test
    fun `mixed priorities order every group as if it were alone`() {
        for (seed in 0 until 80) {
            val scene = RandomWorld(seed)
            scene.placeBuildings(count = 10 + seed % 30)
            scene.addWalkers(count = seed % 20)
            val priorities = RandomPriorities(seed)

            val visuals = WorldRenderPlan.create(
                world = scene.world,
                projection = projection,
                objectPriorityFor = priorities::of,
                entityPriorityFor = priorities::of
            ).filterIsInstance<PrioritizedWorldRenderPrimitive>()

            val drawnPriorities = visuals.map { it.renderPriority }
            assertEquals(drawnPriorities.sorted(), drawnPriorities, "seed $seed")
            for (priority in drawnPriorities.distinct()) {
                assertEquals(
                    scene.orderOfGroupAlone(priority, priorities),
                    visuals.filter { it.renderPriority == priority }.map(::sourceOf),
                    "seed $seed, priority $priority"
                )
            }
        }
    }

    @Test
    fun `updated static plans equal newly prepared plans`() {
        for (seed in 0 until 40) {
            val scene = RandomWorld(
                seed,
                footprints = if (seed % 2 == 0) RandomWorld.RECTANGLES else RandomWorld.IRREGULAR
            )
            val priorities = RandomPriorities(seed)
            scene.placeBuildings(count = 15)
            var updated = WorldRenderPlan.prepareStatic(
                scene.world, projection, objectPriorityFor = priorities::of
            )

            repeat(40) { step ->
                repeat(scene.random.nextInt(4)) { scene.changeBuildings() }
                if (step % 5 == 0) {
                    scene.world.getObjects().randomOrNull(scene.random)?.let(priorities::change)
                }
                updated = WorldRenderPlan.updateStatic(
                    updated, scene.world, projection, objectPriorityFor = priorities::of
                )
                val prepared = WorldRenderPlan.prepareStatic(
                    scene.world, projection, objectPriorityFor = priorities::of
                )

                val message = "seed $seed, step $step"
                assertEquals(prepared.orderedItems, updated.orderedItems, message)
                assertEquals(
                    prepared.orderedObjects.map(WorldObjectPrimitive::sortVolume),
                    updated.orderedObjects.map(WorldObjectPrimitive::sortVolume),
                    message
                )
            }
        }
    }

    @Test
    fun `changed footprint is ordered by the tiles it occupies now`() {
        val world = RandomWorld(seed = 0).world
        val wall = object : Placeable {
            override var footprint = Footprint.square(1)
        }
        val growing = requireNotNull(world.place(wall, 2, 2))
        val neighbor = world.placeOn(listOf(TilePosition(1, 4)))
        val before = WorldRenderPlan.prepareStatic(world, projection)
        assertEquals(listOf(growing, neighbor), before.placedObjects)

        wall.footprint = Footprint.rectangle(1, 4)

        assertEquals(
            listOf(neighbor, growing),
            WorldRenderPlan.updateStatic(before, world, projection).placedObjects
        )
    }

    @Test
    fun `entities beyond the world edge keep their relationships`() {
        for (seed in 0 until 60) {
            val scene = RandomWorld(seed)
            scene.placeBuildings(count = 20)
            repeat(20) {
                scene.world.addEntity(
                    RandomWorld.Walker,
                    EntityPosition(
                        x = scene.random.nextFloat() * 24f - 5f,
                        y = scene.random.nextFloat() * 24f - 5f
                    )
                )
            }

            assertValidPlan(
                scene.world,
                WorldRenderPlan.create(scene.world, projection),
                "seed $seed"
            )
        }
    }

    /** Checks the rules that hold for every plan, however it was created. */
    private fun assertValidPlan(
        world: World,
        plan: List<WorldRenderPrimitive>,
        message: String
    ) {
        assertComplete(world, plan, message)
        assertEquals(
            emptyList(),
            wronglyOrderedPairs(plan.filterIsInstance<PrioritizedWorldRenderPrimitive>()),
            message
        )

        val coveredGround = HashSet<TerrainCell>()
        for (item in plan) {
            when (item) {
                is TerrainCell -> coveredGround += item
                is WorldObjectPrimitive -> item.placedObject.occupiedTiles().forEach { (x, y) ->
                    assertTrue(TerrainCell(x, y) in coveredGround, message)
                }
                is WorldEntityPrimitive -> Unit
            }
        }
    }

    /** Every terrain cell, object and entity occurs exactly once. */
    private fun assertComplete(
        world: World,
        plan: List<WorldRenderPrimitive>,
        message: String
    ) {
        val objects = plan.filterIsInstance<WorldObjectPrimitive>()
        val entities = plan.filterIsInstance<WorldEntityPrimitive>()
        assertEquals(plan.size, plan.toSet().size, message)
        assertEquals(world.width * world.height, plan.count { it is TerrainCell }, message)
        assertEquals(world.getObjects(), objects.map { it.placedObject }.toSet(), message)
        assertEquals(world.getEntities(), entities.map { it.worldEntity }.toSet(), message)
        assertTrue(
            objects.all { it.occupiedTiles == it.placedObject.occupiedTiles() },
            message
        )
    }

    /** Reference order of a world that contains only one priority group. */
    private fun RandomWorld.orderOfGroupAlone(
        priority: Int,
        priorities: RandomPriorities
    ): List<Any> {
        val alone = World(world.width, world.height) { _, _ -> RandomWorld.Ground }
        val originals = HashMap<Any, Any>()
        for (placed in world.getObjects()) {
            if (priorities.of(placed) != priority) continue
            val copy = requireNotNull(alone.place(placed.placeable, placed.x, placed.y))
            originals[copy] = placed
        }
        for (entity in world.getEntities()) {
            if (priorities.of(entity) != priority) continue
            originals[alone.addEntity(entity.entity, entity.position)] = entity
        }
        return ReferenceRenderOrder.of(alone, projection)
            .filterIsInstance<PrioritizedWorldRenderPrimitive>()
            .map { originals.getValue(sourceOf(it)) }
    }

    private fun sourceOf(visual: PrioritizedWorldRenderPrimitive): Any =
        when (visual) {
            is WorldObjectPrimitive -> visual.placedObject
            is WorldEntityPrimitive -> visual.worldEntity
        }

    private fun World.placeOn(tiles: List<TilePosition>): PlacedObject {
        val origin = tiles.first()
        val offsets = tiles.map { TileOffset(it.x - origin.x, it.y - origin.y) }
        val footprint = Footprint.custom(*offsets.toTypedArray())
        return requireNotNull(place(RandomWorld.Building(footprint), origin))
    }

    private fun RandomWorld.changeBuildings() {
        val objects = world.getObjects()
        when (random.nextInt(4)) {
            0, 1 -> placeBuilding()
            2 -> objects.randomOrNull(random)?.let { world.relocate(it, randomTile()) }
            else -> objects.randomOrNull(random)?.let(world::remove)
        }
    }

    /** Takes a small step in any direction, or stays within the world edge. */
    private fun WorldEntity.wander(scene: RandomWorld) {
        val random = scene.random
        val limit = scene.world.width - 0.01f
        teleport(
            EntityPosition(
                (position.x + random.nextFloat() - 0.5f).coerceIn(0f, limit),
                (position.y + random.nextFloat() - 0.5f).coerceIn(0f, limit)
            )
        )
    }

    /** Walks along a rectangle just outside [building], touching its corners. */
    private fun pathAround(building: IsoSortVolume): List<EntityPosition> {
        val steps = 40
        return listOf(0f, 0.3f).flatMap { distance ->
            val left = building.minX - distance
            val right = building.maxX + distance
            val top = building.minY - distance
            val bottom = building.maxY + distance
            (0..steps).flatMap { step ->
                val x = left + (right - left) * step / steps
                val y = top + (bottom - top) * step / steps
                listOf(
                    EntityPosition(x, top),
                    EntityPosition(x, bottom),
                    EntityPosition(left, y),
                    EntityPosition(right, y)
                )
            }
        }.filter { abs(it.x) < 14f && abs(it.y) < 14f }
    }
}
