package com.mefabc24.strata.render.order

/**
 * Back-to-front objects of one render priority, prepared for finding the
 * position of entities between them.
 */
internal class OrderedObjectGroup(
    val renderPriority: Int,
    val objects: List<WorldObjectPrimitive>
) {
    /** Highest ground rank of all objects up to and including an index. */
    private val reachedRanks = LongArray(objects.size)

    /** Lowest [WorldObjectPrimitive.backRank] from an index to the end. */
    private val remainingBackRanks = LongArray(objects.size)

    init {
        var reached = Long.MIN_VALUE
        for (index in objects.indices) {
            reached = maxOf(reached, objects[index].groundRank)
            reachedRanks[index] = reached
        }

        var remaining = Long.MAX_VALUE
        for (index in objects.indices.reversed()) {
            remaining = minOf(remaining, objects[index].backRank)
            remainingBackRanks[index] = remaining
        }
    }

    /** Returns how many objects of this group are drawn before [entity]. */
    fun countBefore(
        entity: WorldEntityPrimitive,
        depthOrder: Comparator<IsoSortable>,
        metrics: IsoRenderOrderMetrics?
    ): Int {
        // Everything that ends on ground behind the entity is drawn first.
        var count = countOnGroundBehind(entity.groundRank)

        /*
         * Large objects can reach further to the front and still be behind the
         * entity. Their back corner is always behind the entity's ground, which
         * limits the search to objects at a similar depth.
         */
        var index = count
        while (
            index < objects.size &&
            remainingBackRanks[index] < entity.groundRank
        ) {
            metrics?.let { it.relationChecks++ }
            if (
                objects[index].sortVolume.relationTo(entity.sortVolume) ==
                IsoSpatialRelation.BEHIND
            ) {
                count = index + 1
            }
            index++
        }

        /*
         * The next objects may have waited for the same predecessor and stand
         * further back than the entity. All others have a greater depth.
         */
        while (
            count < objects.size &&
            depthOrder.compare(objects[count], entity) < 0
        ) {
            count++
        }
        return count
    }

    /** Ground rank reached by [entity] and the [count] objects before it. */
    fun rankAfter(count: Int, entity: WorldEntityPrimitive): Long =
        if (count == 0) {
            entity.groundRank
        } else {
            maxOf(reachedRanks[count - 1], entity.groundRank)
        }

    private fun countOnGroundBehind(rank: Long): Int {
        var low = 0
        var high = objects.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (reachedRanks[middle] < rank) low = middle + 1 else high = middle
        }
        return low
    }
}

/**
 * Inserts entities into objects that are already ordered back to front.
 *
 * An entity never changes the order of the objects around it: whatever is
 * definitely behind the entity is also definitely behind everything in front
 * of the entity. One position between the objects therefore respects all of
 * its relationships, and no dependency graph is needed. Entities at the same
 * position are sorted by depth, which includes every relationship between two
 * points.
 */
internal class EntityInsertion(
    private val groups: List<OrderedObjectGroup>,
    private val depthOrder: Comparator<IsoSortable>,
    private val metrics: IsoRenderOrderMetrics? = null
) {
    private class Placement(
        val entity: WorldEntityPrimitive,
        val objectsBefore: Int,
        val rank: Long
    )

    private val placements = ArrayList<Placement>()

    fun add(entity: WorldEntityPrimitive) {
        var objectsBefore = 0
        for (group in groups) {
            if (group.renderPriority > entity.renderPriority) break
            if (group.renderPriority == entity.renderPriority) {
                val count = group.countBefore(entity, depthOrder, metrics)
                placements += Placement(
                    entity = entity,
                    objectsBefore = objectsBefore + count,
                    rank = group.rankAfter(count, entity)
                )
                return
            }
            objectsBefore += group.objects.size
        }
        placements += Placement(entity, objectsBefore, entity.groundRank)
    }

    /** Returns all objects and added entities back to front. */
    fun resolve(): List<PrioritizedWorldRenderPrimitive> {
        // The sort is stable, so identical entities keep their insertion order.
        placements.sortWith { first, second ->
            var result = first.objectsBefore.compareTo(second.objectsBefore)
            if (result == 0) {
                result = first.entity.renderPriority.compareTo(second.entity.renderPriority)
            }
            if (result == 0) result = first.rank.compareTo(second.rank)
            if (result == 0) result = depthOrder.compare(first.entity, second.entity)
            result
        }

        val visuals = ArrayList<PrioritizedWorldRenderPrimitive>(
            groups.sumOf { it.objects.size } + placements.size
        )
        var next = 0
        var objectCount = 0
        for (group in groups) {
            for (placed in group.objects) {
                while (
                    next < placements.size &&
                    placements[next].objectsBefore == objectCount
                ) {
                    visuals += placements[next++].entity
                }
                visuals += placed
                objectCount++
            }
        }
        while (next < placements.size) {
            visuals += placements[next++].entity
        }
        return visuals
    }
}
