package com.mefabc24.strata.render.order

import com.mefabc24.strata.iso.IsoProjection
import com.mefabc24.strata.iso.TileGeometry
import com.mefabc24.strata.render.preview.PlacementPreview
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.Entity
import com.mefabc24.strata.world.EntityPosition
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WorldRenderPlanTest {

    private class TestTile : Tile

    private class Tree : Placeable {
        override val footprint = Footprint.square(1)
    }

    private class House : Placeable {
        override val footprint = Footprint.square(4)
    }

    private data class Walker(val id: Int) : Entity

    private val projection = IsoProjection(
        TileGeometry(width = 32f, height = 24f)
    )

    @Test
    fun `flat terrain orders back cells before front cells`() {
        val metrics = IsoRenderOrderMetrics()
        val plan = WorldRenderPlan.create(
            world = world(size = 3),
            projection = projection,
            metrics = metrics
        )

        assertEquals(9, plan.size)
        assertTrue(plan.all { it is TerrainCell })
        assertTrue(plan.indexOfCell(0, 0) < plan.indexOfCell(1, 0))
        assertTrue(plan.indexOfCell(0, 0) < plan.indexOfCell(0, 1))
        assertTrue(plan.indexOfCell(1, 0) < plan.indexOfCell(2, 0))
        assertEquals(0, metrics.relationChecks)
    }

    @Test
    fun `each world coordinate creates one flat terrain cell`() {
        val world = world()

        val plan = WorldRenderPlan.create(world, projection)

        assertEquals(world.width * world.height, plan.size)
        assertEquals(
            TerrainCell(x = 1, y = 1),
            plan.single { it is TerrainCell && it.x == 1 && it.y == 1 }
        )
    }

    @Test
    fun `house on flat ground follows every supporting terrain cell`() {
        val world = world()
        val house = requireNotNull(world.place(House(), 1, 1))

        assertSupportingTerrainBeforeObject(world, house)
    }

    @Test
    fun `tree in front of large house renders after house`() {
        val world = world(size = 10)
        val house = requireNotNull(world.place(House(), 2, 2))
        val tree = requireNotNull(world.place(Tree(), 6, 3))
        val plan = WorldRenderPlan.create(world, projection)

        assertTrue(plan.indexOfObject(house) < plan.indexOfObject(tree))
    }

    @Test
    fun `tree behind large house renders before house`() {
        val world = world(size = 10)
        val house = requireNotNull(world.place(House(), 2, 2))
        val tree = requireNotNull(world.place(Tree(), 1, 3))
        val plan = WorldRenderPlan.create(world, projection)

        assertTrue(plan.indexOfObject(tree) < plan.indexOfObject(house))
    }

    @Test
    fun `entity changes from behind to in front of the same object`() {
        val world = world(size = 10)
        val house = requireNotNull(world.place(House(), 2, 2))
        val entity = world.addEntity(Walker(1), EntityPosition(0.5f, 0.5f))

        val behindPlan = WorldRenderPlan.create(world, projection)
        assertTrue(
            behindPlan.indexOfEntity(entity) < behindPlan.indexOfObject(house)
        )

        entity.teleport(EntityPosition(7.5f, 7.5f))
        val frontPlan = WorldRenderPlan.create(world, projection)
        assertTrue(
            frontPlan.indexOfObject(house) < frontPlan.indexOfEntity(entity)
        )
    }

    @Test
    fun `entities follow their supporting terrain and order deterministically`() {
        val world = world(size = 8)
        val first = world.addEntity(Walker(1), EntityPosition(2.5f, 3.5f))
        val second = world.addEntity(Walker(2), EntityPosition(2.5f, 3.5f))

        val plan = WorldRenderPlan.create(world, projection)
        val terrainIndex = plan.indexOfCell(2, 3)

        assertTrue(terrainIndex < plan.indexOfEntity(first))
        assertTrue(terrainIndex < plan.indexOfEntity(second))
        repeat(5) {
            assertEquals(plan, WorldRenderPlan.create(world, projection))
        }
    }

    @Test
    fun `moving entity reuses static object relationships`() {
        val world = world(size = 12)

        val objects = (0 until 6).map { index ->
            requireNotNull(
                world.place(
                    Tree(),
                    index + 1,
                    index + 1
                )
            )
        }

        val staticMetrics = IsoRenderOrderMetrics()

        val staticPlan = WorldRenderPlan.prepareStatic(
            world = world,
            projection = projection,
            metrics = staticMetrics
        )

        val staticOrder = staticPlan.orderedItems

        assertEquals(
            0,
            staticMetrics.relationChecks
        )

        val entity = world.addEntity(
            Walker(1),
            EntityPosition(0.5f, 0.5f)
        )

        repeat(5) { step ->
            entity.teleport(
                EntityPosition(
                    x = step + 0.5f,
                    y = step + 0.5f
                )
            )

            val dynamicMetrics = IsoRenderOrderMetrics()

            val dynamicPlan = WorldRenderPlan.withEntities(
                staticPlan = staticPlan,
                world = world,
                projection = projection,
                metrics = dynamicMetrics
            )

            val staticItemsAfterDynamicInsert =
                dynamicPlan.filterNot { it is WorldEntityPrimitive }

            assertEquals(
                staticOrder,
                staticItemsAfterDynamicInsert
            )

            assertEquals(
                objects.filter { it.x < step },
                dynamicPlan
                    .takeWhile { it !is WorldEntityPrimitive }
                    .filterIsInstance<WorldObjectPrimitive>()
                    .map(WorldObjectPrimitive::placedObject)
            )

            assertTrue(dynamicMetrics.relationChecks <= objects.size)
        }
    }

    @Test
    fun `adding one single tile object needs no spatial relation checks`() {
        val world = world(size = 50)

        repeat(500) { index ->
            val x = index % 50
            val y = index / 50

            requireNotNull(
                world.place(
                    Tree(),
                    x,
                    y
                )
            )
        }

        val previous = WorldRenderPlan.prepareStatic(
            world = world,
            projection = projection
        )

        val added = requireNotNull(
            world.place(
                Tree(),
                0,
                20
            )
        )

        val metrics = IsoRenderOrderMetrics()

        val updated = WorldRenderPlan.updateStatic(
            previous = previous,
            world = world,
            projection = projection,
            metrics = metrics
        )

        assertTrue(
            updated.orderedItems.any {
                it is WorldObjectPrimitive &&
                        it.placedObject === added
            }
        )

        assertEquals(
            0,
            metrics.relationChecks
        )
    }

    @Test
    fun `removing one object preserves static order without relation checks`() {
        val world = world(size = 12)

        val objects = (0 until 6).map { index ->
            requireNotNull(
                world.place(
                    Tree(),
                    index + 1,
                    index + 1
                )
            )
        }

        val previous = WorldRenderPlan.prepareStatic(
            world = world,
            projection = projection
        )

        assertTrue(
            world.remove(objects[2])
        )

        val metrics = IsoRenderOrderMetrics()

        val updated = WorldRenderPlan.updateStatic(
            previous = previous,
            world = world,
            projection = projection,
            metrics = metrics
        )

        assertEquals(
            0,
            metrics.relationChecks
        )

        assertTrue(
            updated.orderedItems.none {
                it is WorldObjectPrimitive &&
                        it.placedObject === objects[2]
            }
        )
    }

    @Test
    fun `relocating an object refreshes its spatial primitive data`() {
        val world = world(size = 12)
        val placed = requireNotNull(world.place(House(), 1, 1))
        val previous = WorldRenderPlan.prepareStatic(world, projection)

        assertTrue(world.relocate(placed, TilePosition(6, 5)))

        val updated = WorldRenderPlan.updateStatic(previous, world, projection)
        val primitive = updated.orderedItems
            .filterIsInstance<WorldObjectPrimitive>()
            .single { it.placedObject === placed }

        assertEquals(placed.occupiedTiles(), primitive.occupiedTiles)
        assertEquals(IsoSortVolume(6, 10, 5, 9), primitive.sortVolume)
        assertTrue(primitive.occupiedTiles.none { it.x < 6 || it.y < 5 })
    }

    @Test
    fun `relocating an object from behind to in front changes render order`() {
        val world = world(size = 8)
        val rear = requireNotNull(world.place(Tree(), 3, 3))
        val futureFront = requireNotNull(world.place(Tree(), 1, 1))
        val previous = WorldRenderPlan.prepareStatic(world, projection)

        assertTrue(
            previous.orderedItems.indexOfObject(futureFront) <
                    previous.orderedItems.indexOfObject(rear)
        )
        assertTrue(world.relocate(futureFront, TilePosition(4, 4)))

        val updated = WorldRenderPlan.updateStatic(previous, world, projection)

        assertTrue(
            updated.orderedItems.indexOfObject(rear) <
                    updated.orderedItems.indexOfObject(futureFront)
        )
    }

    @Test
    fun `final render order does not depend on an objects spawn position`() {
        val directWorld = world(size = 8)
        val directRear = requireNotNull(directWorld.place(Tree(), 3, 3))
        val directFront = requireNotNull(directWorld.place(Tree(), 4, 4))
        val directPlan = WorldRenderPlan.prepareStatic(directWorld, projection)

        val movedWorld = world(size = 8)
        val movedRear = requireNotNull(movedWorld.place(Tree(), 3, 3))
        val movedFront = requireNotNull(movedWorld.place(Tree(), 1, 1))
        val beforeMove = WorldRenderPlan.prepareStatic(movedWorld, projection)
        assertTrue(movedWorld.relocate(movedFront, TilePosition(4, 4)))
        val movedPlan = WorldRenderPlan.updateStatic(beforeMove, movedWorld, projection)

        assertEquals(
            directPlan.orderedItems.renderSignature(directRear, directFront),
            movedPlan.orderedItems.renderSignature(movedRear, movedFront)
        )
    }

    @Test
    fun `no-op and failed relocations preserve the static plan`() {
        val world = world(size = 8)
        val moving = requireNotNull(world.place(Tree(), 1, 1))
        requireNotNull(world.place(Tree(), 3, 3))
        val previous = WorldRenderPlan.prepareStatic(world, projection)

        assertTrue(world.relocate(moving, TilePosition(1, 1)))
        assertSame(previous, WorldRenderPlan.updateStatic(previous, world, projection))

        assertFalse(world.relocate(moving, TilePosition(3, 3)))
        assertSame(previous, WorldRenderPlan.updateStatic(previous, world, projection))
    }

    @Test
    fun `object behind foreground terrain renders before its cell`() {
        val world = world()
        val tree = requireNotNull(world.place(Tree(), 1, 2))

        val plan = WorldRenderPlan.create(world, projection)
        val treeIndex = plan.indexOfObject(tree)
        val terrainIndices = plan.indices.filter { index ->
            plan[index].isTerrainAt(4, 2)
        }

        assertTrue(terrainIndices.all { treeIndex < it })
    }

    @Test
    fun `object in front of background terrain renders after its cell`() {
        val world = world()
        val tree = requireNotNull(world.place(Tree(), 4, 2))

        val plan = WorldRenderPlan.create(world, projection)
        val treeIndex = plan.indexOfObject(tree)
        val terrainIndices = plan.indices.filter { index ->
            plan[index].isTerrainAt(1, 2)
        }

        assertTrue(terrainIndices.all { it < treeIndex })
    }

    @Test
    fun `flat terrain produces a stable complete plan`() {
        val world = world(size = 12)

        val first = WorldRenderPlan.create(world, projection)
        repeat(5) {
            assertEquals(first, WorldRenderPlan.create(world, projection))
        }
        assertEquals(first.size, first.toSet().size)
    }

    @Test
    fun `large world checks only object relationship candidates`() {
        val world = world(size = 50)
        val objects = listOf(
            requireNotNull(world.place(Tree(), 2, 2)),
            requireNotNull(world.place(Tree(), 8, 5)),
            requireNotNull(world.place(Tree(), 15, 12)),
            requireNotNull(world.place(Tree(), 23, 30)),
            requireNotNull(world.place(Tree(), 35, 18)),
            requireNotNull(world.place(Tree(), 44, 44))
        )

        val metrics = IsoRenderOrderMetrics()
        val first = WorldRenderPlan.create(world, projection, metrics = metrics)

        assertEquals(2_500 + objects.size, first.size)
        assertEquals(
            0,
            metrics.relationChecks
        )
        assertTrue(metrics.relationChecks < 100)

        repeat(10) {
            val nextMetrics = IsoRenderOrderMetrics()
            val firstPlan = WorldRenderPlan.create(
                world,
                projection,
                metrics = nextMetrics
            )
            val secondPlan = WorldRenderPlan.create(world, projection)

            assertEquals(firstPlan, secondPlan)
            assertEquals(firstPlan.size, firstPlan.toSet().size)
            assertEquals(0, nextMetrics.relationChecks)
        }
    }

    @Test
    fun `placement previews are appended last in input order`() {
        val world = world()
        requireNotNull(world.place(House(), 1, 1))
        val previews = listOf(
            PlacementPreview(
                placedObject = PlacedObject(Tree(), 5, 5),
                valid = true
            ),
            PlacementPreview(
                placedObject = PlacedObject(Tree(), 6, 5),
                valid = false
            )
        )

        val normalItems = WorldRenderPlan.create(world, projection)
        val plan = WorldRenderPlan.withPreviews(
            normalItems = normalItems,
            previews = previews
        )

        assertTrue(plan.take(normalItems.size).all { it is WorldRenderPrimitive })
        assertTrue(plan.takeLast(2).all { it is PreviewRenderItem })
        assertEquals(
            previews,
            plan.takeLast(2).map { (it as PreviewRenderItem).preview }
        )
    }

    @Test
    fun `bulk object additions update the static plan`() {
        val world = world(size = 50)

        val existingCount = 500
        val addedCount = 500

        repeat(existingCount) { index ->
            requireNotNull(
                world.place(
                    Tree(),
                    index % 50,
                    index / 50
                )
            )
        }

        val previous = WorldRenderPlan.prepareStatic(
            world = world,
            projection = projection
        )

        repeat(addedCount) { index ->
            val position = existingCount + index

            requireNotNull(
                world.place(
                    Tree(),
                    position % 50,
                    position / 50
                )
            )
        }

        val metrics = IsoRenderOrderMetrics()

        val updated = WorldRenderPlan.updateStatic(
            previous = previous,
            world = world,
            projection = projection,
            metrics = metrics
        )

        assertEquals(
            world.width * world.height +
                    existingCount +
                    addedCount,
            updated.orderedItems.size
        )

        assertEquals(
            0,
            metrics.relationChecks
        )

        for (placed in world.getObjects()) {
            val objectIndex =
                updated.orderedItems.indexOfObject(placed)

            for (position in placed.occupiedTiles()) {
                assertTrue(
                    updated.orderedItems.indexOfCell(
                        position.x,
                        position.y
                    ) < objectIndex
                )
            }
        }
    }

    @Test
    fun `single tile objects follow the multi tile object behind them`() {
        val world = world(size = 12)

        val house = requireNotNull(
            world.place(
                House(),
                2,
                2
            )
        )

        val previous = WorldRenderPlan.prepareStatic(
            world = world,
            projection = projection
        )

        val treeInFront = requireNotNull(
            world.place(
                Tree(),
                7,
                4
            )
        )

        // Stands further back than the front of the house and still covers it.
        val treeBeside = requireNotNull(
            world.place(
                Tree(),
                6,
                2
            )
        )

        val metrics = IsoRenderOrderMetrics()

        val updated = WorldRenderPlan.updateStatic(
            previous = previous,
            world = world,
            projection = projection,
            metrics = metrics
        )

        assertTrue(metrics.relationChecks <= 2)

        assertTrue(
            updated.orderedItems.indexOfObject(house) <
                    updated.orderedItems.indexOfObject(treeInFront)
        )
        assertTrue(
            updated.orderedItems.indexOfObject(house) <
                    updated.orderedItems.indexOfObject(treeBeside)
        )
    }

    private fun assertSupportingTerrainBeforeObject(
        world: World,
        placed: PlacedObject
    ) {
        val plan = WorldRenderPlan.create(world, projection)
        val objectIndex = plan.indexOfObject(placed)

        for (position in placed.occupiedTiles()) {
            val supportingIndices = plan.indices.filter { index ->
                plan[index].isTerrainAt(position.x, position.y)
            }

            assertTrue(supportingIndices.isNotEmpty())
            assertTrue(
                supportingIndices.all { it < objectIndex },
                "Supporting terrain $position rendered after its object."
            )
        }
    }

    private fun WorldRenderPrimitive.isTerrainAt(x: Int, y: Int): Boolean {
        return when (this) {
            is TerrainCell -> this.x == x && this.y == y
            is WorldObjectPrimitive -> false
            is WorldEntityPrimitive -> false
        }
    }

    private fun List<WorldRenderPrimitive>.indexOfCell(x: Int, y: Int): Int {
        return indexOfFirst {
            it is TerrainCell && it.x == x && it.y == y
        }.also { check(it >= 0) }
    }

    private fun List<WorldRenderPrimitive>.indexOfObject(
        placed: PlacedObject
    ): Int {
        return indexOfFirst {
            it is WorldObjectPrimitive && it.placedObject === placed
        }.also { check(it >= 0) }
    }

    private fun List<WorldRenderPrimitive>.indexOfEntity(
        entity: com.mefabc24.strata.world.WorldEntity
    ): Int {
        return indexOfFirst {
            it is WorldEntityPrimitive && it.worldEntity === entity
        }.also { check(it >= 0) }
    }

    private fun List<WorldRenderPrimitive>.renderSignature(
        rear: PlacedObject,
        front: PlacedObject
    ): List<String> = map { primitive ->
        when (primitive) {
            is TerrainCell -> "terrain:${primitive.x},${primitive.y}"
            is WorldObjectPrimitive -> when (primitive.placedObject) {
                rear -> "rear"
                front -> "front"
                else -> error("Unexpected object in render plan.")
            }
            is WorldEntityPrimitive -> error("Unexpected entity in static render plan.")
        }
    }

    private fun world(size: Int = 8): World {
        return World(size, size) { _, _ -> TestTile() }
    }
}
