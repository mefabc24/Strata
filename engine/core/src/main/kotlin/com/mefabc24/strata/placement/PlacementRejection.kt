package com.mefabc24.strata.placement

import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.TilePosition

/**
 * Marker for a game-defined reason to reject a placement.
 *
 * Strata passes identifiers through but never interprets them. Games commonly
 * implement this with an enum and choose the presentation themselves.
 */
interface PlacementRejectionId

/**
 * Explains why game rules reject a placement.
 *
 * [id] identifies the violated rule. [detail] can carry additional information
 * for this one position; it is not meant to identify the rule.
 */
data class PlacementRejection(
    val id: PlacementRejectionId? = null,
    val detail: String? = null
)

/** Returns the reason to reject a placement, or null to allow it. */
typealias PlacementRejectionResolver = (
    placeable: Placeable,
    position: TilePosition
) -> PlacementRejection?
