package com.mefabc24.strata.placement

import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Guarantees that let games limit a whole batch without support by the engine.
 *
 * [Budget] is the pattern from `Documentation/Placement.md`.
 */
class PlacementBatchRulesTest {
    private enum class Rule : PlacementRejectionId { TOO_EXPENSIVE }

    private object Ground : Tile
    private class Building(size: Int = 1) : Placeable {
        override val footprint = Footprint.square(size)
    }

    private class Budget(var gold: Int, private val cost: Int) {
        private var reserved: Int? = null

        fun <T> forBatch(action: () -> T): T {
            reserved = 0
            return try {
                action()
            } finally {
                reserved = null
            }
        }

        fun rejectionFor(): PlacementRejection? {
            val alreadyReserved = reserved ?: 0
            val missing = alreadyReserved + cost - gold
            if (missing > 0) return PlacementRejection(Rule.TOO_EXPENSIVE, "$missing")
            if (reserved != null) reserved = alreadyReserved + cost
            return null
        }
    }

    private val world = World(10, 10) { _, _ -> Ground }
    private val budget = Budget(gold = 50, cost = 20)
    private val asked = mutableListOf<TilePosition>()

    private fun placement(size: Int = 1) = PlacementController(
        world = world,
        placementValidator = { _, position -> position.y != 9 },
        rejectionFor = { _, position ->
            asked += position
            budget.rejectionFor()
        }
    ).apply { selectedFactory = { Building(size) } }

    @Test
    fun `rules see each origin once in order and only if everything else accepts it`() {
        val placement = placement(size = 2)
        world.place(Building(), 4, 0)
        budget.gold = 1000
        val origins = listOf(
            TilePosition(0, 0),
            TilePosition(1, 0), // Overlaps the first origin.
            TilePosition(4, 0), // Occupied.
            TilePosition(9, 0), // Outside the world.
            TilePosition(0, 0), // Repeated.
            TilePosition(6, 0)
        )
        val accepted = listOf(TilePosition(0, 0), TilePosition(6, 0))

        placement.previewAt(origins)
        assertEquals(accepted, asked)

        asked.clear()
        val placed = placement.placeAt(origins)
        assertEquals(accepted, asked)
        assertEquals(accepted, placed.map { TilePosition(it.x, it.y) })
    }

    @Test
    fun `positions refused by the validator do not reach the second rule`() {
        placement().previewAt(listOf(TilePosition(0, 9), TilePosition(0, 8)))

        assertEquals(listOf(TilePosition(0, 8)), asked)
    }

    @Test
    fun `a budget limits preview and placement of a batch in the same way`() {
        val placement = placement()
        world.place(Building(), 1, 0)
        val origins = (0..4).map { TilePosition(it, 0) }

        budget.forBatch { placement.previewAt(origins) }
        val previewed = placement.previewDiagnostics
        val placed = budget.forBatch { placement.placeAt(origins) }

        assertEquals(
            listOf(
                null,
                PlacementFailureReason.OCCUPIED_TILE,
                null,
                PlacementFailureReason.EXTERNAL_VALIDATOR_REJECTED,
                PlacementFailureReason.EXTERNAL_VALIDATOR_REJECTED
            ),
            previewed.map(PlacementDiagnostic::reason)
        )
        assertEquals("10", previewed.last().detail)
        assertEquals(Rule.TOO_EXPENSIVE, previewed.last().rejectionId)
        assertEquals(previewed, placement.lastPlacementDiagnostics)
        assertEquals(listOf(0, 2), placed.map { it.x })
    }

    @Test
    fun `a budget limits a path including its last segment`() {
        val placement = placement()
        val path = placement.path

        budget.forBatch { path.begin(TilePosition(0, 0)) }
        budget.forBatch { path.addWaypoint(TilePosition(1, 0)) }
        budget.forBatch { path.update(TilePosition(5, 0)) }
        val previewed = placement.previewDiagnostics
        val placed = budget.forBatch { path.finish() }

        assertEquals(listOf(true, true, false, false, false, false), previewed.map { it.valid })
        assertEquals(previewed, placement.lastPlacementDiagnostics)
        assertEquals(listOf(0, 1), placed.map { it.x })
    }

    @Test
    fun `single positions outside a batch are checked on their own`() {
        val placement = placement()

        repeat(5) { placement.update(TilePosition(0, 0)) }

        assertNull(placement.currentDiagnostic?.reason)
    }

    @Test
    fun `controllers for other worlds can use rules bound to their world`() {
        val other = World(10, 10) { _, _ -> Ground }
        other.place(Building(), 5, 5)
        fun controllerFor(world: World) = PlacementController(
            world = world,
            rejectionFor = { _, _ ->
                if (world.placedObjectCount > 0) PlacementRejection(detail = "full") else null
            }
        )

        val position = TilePosition(0, 0)
        assertEquals(true, controllerFor(world).diagnose(Building(), position).valid)
        assertEquals("full", controllerFor(other).diagnose(Building(), position).detail)
    }
}
