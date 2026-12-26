package com.mefabc24.strata.placement

import com.mefabc24.strata.debug.DebugActionMessages
import com.mefabc24.strata.debug.ui.gameExplanation
import com.mefabc24.strata.debug.ui.placementDiagnosticRows
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlacementRejectionTest {
    private enum class Rule : PlacementRejectionId { NO_ROAD, TOO_EXPENSIVE }

    private object TestTile : Tile
    private class Building : Placeable {
        override val footprint = Footprint.square(1)
    }

    private val world = World(4, 4) { _, _ -> TestTile }
    private val checked = mutableListOf<TilePosition>()

    /** Rejects the second row with detail and the third row with an ID only. */
    private fun controller(validator: PlacementValidator = { _, _ -> true }) =
        PlacementSettings().apply {
            validator(validator)
            rejectionFor { _, position ->
                checked += position
                when (position.y) {
                    1 -> PlacementRejection(Rule.TOO_EXPENSIVE, "missing ${position.x}")
                    2 -> PlacementRejection(Rule.NO_ROAD)
                    else -> null
                }
            }
        }.copy().createController(world).apply { selectedFactory = ::Building }

    @Test
    fun `hover preview and placement report the same game reason`() {
        val placement = controller()

        placement.update(TilePosition(3, 1))
        val hovered = assertNotNull(placement.currentDiagnostic)
        assertNull(placement.placeAt(TilePosition(3, 1)))

        assertEquals(
            PlacementDiagnostic(
                valid = false,
                reason = PlacementFailureReason.EXTERNAL_VALIDATOR_REJECTED,
                detail = "missing 3",
                rejectionId = Rule.TOO_EXPENSIVE
            ),
            hovered
        )
        assertEquals(listOf(hovered), placement.previewDiagnostics)
        assertEquals(listOf(hovered), placement.lastPlacementDiagnostics)
        assertEquals(0, world.placedObjectCount)
    }

    @Test
    fun `batch placement explains skipped origins in order`() {
        val placement = controller()
        val origins = listOf(
            TilePosition(0, 0), TilePosition(0, 2), TilePosition(0, 0), TilePosition(9, 9)
        )

        val placed = placement.placeAt(origins)

        assertEquals(1, placed.size)
        assertEquals(
            listOf(null, Rule.NO_ROAD, null),
            placement.lastPlacementDiagnostics.map(PlacementDiagnostic::rejectionId)
        )
        assertEquals(
            listOf(
                null,
                PlacementFailureReason.EXTERNAL_VALIDATOR_REJECTED,
                PlacementFailureReason.FOOTPRINT_OUTSIDE_WORLD
            ),
            placement.lastPlacementDiagnostics.map(PlacementDiagnostic::reason)
        )
    }

    @Test
    fun `finished paths keep their results after the previews are cleared`() {
        val placement = controller()
        placement.path.begin(TilePosition(0, 0))

        val placed = placement.path.finish(TilePosition(0, 2))

        assertEquals(1, placed.size)
        assertTrue(placement.previews.isEmpty())
        assertEquals(
            listOf(null, Rule.TOO_EXPENSIVE, Rule.NO_ROAD),
            placement.lastPlacementDiagnostics.map(PlacementDiagnostic::rejectionId)
        )
    }

    @Test
    fun `game rules run once per check and only after the engine accepted`() {
        val placement = controller()
        world.place(Building(), 1, 0)

        placement.diagnose(Building(), TilePosition(1, 0))
        placement.diagnose(Building(), TilePosition(-1, 0))
        placement.diagnose(Building(), TilePosition(0, 0), setOf(TilePosition(0, 0)))
        assertTrue(checked.isEmpty())

        placement.placeAt(TilePosition(2, 0))
        assertEquals(listOf(TilePosition(2, 0)), checked)
    }

    @Test
    fun `boolean validators still reject without a game reason`() {
        val placement = controller(validator = { _, position -> position.x != 0 })

        val diagnostic = placement.diagnose(Building(), TilePosition(0, 1))

        assertEquals(PlacementFailureReason.EXTERNAL_VALIDATOR_REJECTED, diagnostic.reason)
        assertNull(diagnostic.rejectionId)
        assertNull(diagnostic.detail)
        assertTrue(checked.isEmpty())
        assertEquals(
            Rule.TOO_EXPENSIVE,
            placement.diagnose(Building(), TilePosition(1, 1)).rejectionId
        )
    }

    @Test
    fun `unavailable placement reports no results`() {
        val placement = controller()
        placement.placeAt(TilePosition(0, 1))
        assertEquals(1, placement.lastPlacementDiagnostics.size)

        placement.enabled = false
        placement.placeAt(TilePosition(0, 1))
        assertTrue(placement.lastPlacementDiagnostics.isEmpty())

        placement.enabled = true
        placement.selectedFactory = null
        placement.placeAt(listOf(TilePosition(0, 1)))
        assertTrue(placement.lastPlacementDiagnostics.isEmpty())
    }

    @Test
    fun `engine failures cannot carry a game reason`() {
        assertFailsWith<IllegalArgumentException> {
            PlacementDiagnostic(
                false, PlacementFailureReason.OCCUPIED_TILE, null, Rule.NO_ROAD
            )
        }
    }

    @Test
    fun `debug output shows the game reason`() {
        val diagnostic = controller().diagnose(Building(), TilePosition(2, 1))

        assertEquals("TOO_EXPENSIVE - missing 2", diagnostic.gameExplanation())
        assertEquals(
            "External validator rejected placement: TOO_EXPENSIVE - missing 2",
            placementDiagnosticRows(true, listOf(diagnostic)).last().value
        )
        assertEquals(
            "Object placement rejected: TOO_EXPENSIVE - missing 2",
            DebugActionMessages.placementRejected(
                diagnostic.reason, diagnostic.gameExplanation()
            )
        )
    }
}
