package com.mefabc24.strata.render.order

import com.mefabc24.strata.iso.IsoProjection
import com.mefabc24.strata.world.World
import kotlin.math.floor

/**
 * Direct statement of the isometric ordering rules for one priority group.
 *
 * Terrain, objects and entities share a single dependency graph. A visual
 * follows the terrain it stands on and everything that is definitely behind
 * it; items without a relationship are sorted by depth. Comparing every pair
 * is far too slow for rendering, but cannot miss a relationship, so optimized
 * plans are checked against this order.
 */
internal object ReferenceRenderOrder {

    fun of(world: World, projection: IsoProjection): List<WorldRenderPrimitive> {
        val terrain = (0 until world.width * world.height).map { index ->
            TerrainCell(x = index % world.width, y = index / world.width)
        }
        val visuals = world.getObjects().map { WorldObjectPrimitive(it) } +
            world.getEntities().map { WorldEntityPrimitive(it) }
        val items = terrain + visuals
        val order = StableDependencyOrder(
            items = items,
            comparator = IsoRenderOrder.comparator(projection)
        )

        for (index in terrain.size until items.size) {
            for (cell in supportingCells(items[index], world)) {
                order.add(before = cell, after = index)
            }
            for (other in terrain.size until items.size) {
                if (
                    items[other].sortVolume.relationTo(items[index].sortVolume) ==
                    IsoSpatialRelation.BEHIND
                ) {
                    order.add(before = other, after = index)
                }
            }
        }
        return order.resolve()
    }

    private fun supportingCells(item: WorldRenderPrimitive, world: World): List<Int> =
        when (item) {
            is TerrainCell -> emptyList()
            is WorldObjectPrimitive -> item.placedObject.occupiedTiles().map { (x, y) ->
                y * world.width + x
            }
            is WorldEntityPrimitive -> {
                val x = floor(item.worldEntity.position.x).toInt()
                val y = floor(item.worldEntity.position.y).toInt()
                if (world.getTile(x, y) == null) emptyList() else listOf(y * world.width + x)
            }
        }
}

/**
 * Pairs that [items] draws in the wrong order: the second item is definitely
 * behind the first although both belong to the same priority group.
 */
internal fun wronglyOrderedPairs(
    items: List<PrioritizedWorldRenderPrimitive>
): List<Pair<PrioritizedWorldRenderPrimitive, PrioritizedWorldRenderPrimitive>> = buildList {
    for (first in items.indices) {
        for (second in first + 1 until items.size) {
            if (
                items[first].renderPriority == items[second].renderPriority &&
                items[second].sortVolume.relationTo(items[first].sortVolume) ==
                IsoSpatialRelation.BEHIND
            ) {
                add(items[first] to items[second])
            }
        }
    }
}
