package com.mefabc24.strata.render.order

import java.util.PriorityQueue

/**
 * Orders placed objects of one render priority back to front.
 *
 * Objects are visited by the front-most ground they stand on and drawn as soon
 * as nothing undrawn is definitely behind them. An object that has to wait is
 * drawn directly after the last object it waited for.
 *
 * An object can only be behind another one if its back corner is behind the
 * other's front-most ground. The search for undrawn objects therefore ends
 * where all remaining objects start further to the front, and only objects at
 * a similar depth are compared.
 */
internal class ObjectDepthOrder(
    objects: Collection<WorldObjectPrimitive>,
    private val depthOrder: Comparator<IsoSortable>,
    private val metrics: IsoRenderOrderMetrics? = null
) {
    private class Node(val placed: WorldObjectPrimitive) {
        /** Number of undrawn objects that are definitely behind this one. */
        var blockers = 0

        /** Objects that cannot be drawn before this one. */
        val waiting = ArrayList<Node>(0)

        var drawn = false
    }

    private val byGround: List<WorldObjectPrimitive> =
        objects.sortedWith { first, second ->
            val result = first.groundRank.compareTo(second.groundRank)
            if (result != 0) result else depthOrder.compare(first, second)
        }
    private val nodes = byGround.map(::Node)
    private val remainingBackRanks = remainingBackRanks(byGround)

    private val nodeOrder = Comparator<Node> { first, second ->
        depthOrder.compare(first.placed, second.placed)
    }
    private val blocked = ArrayList<Node>()
    private val ready = PriorityQueue(nodeOrder)
    private val ordered = ArrayList<WorldObjectPrimitive>(objects.size)

    fun resolve(): List<WorldObjectPrimitive> {
        for (index in nodes.indices) {
            val node = nodes[index]
            findBlockers(index)
            if (node.blockers == 0) draw(node) else blocked += node
        }

        /*
         * Rectangular objects never block each other in a cycle. The bounds of
         * irregular footprints can overlap, though, so a cycle is possible. It
         * is broken at the object with the smallest depth.
         */
        while (blocked.isNotEmpty()) {
            draw(blocked.minWith(nodeOrder))
        }
        return ordered
    }

    private fun findBlockers(index: Int) {
        val node = nodes[index]
        for (other in blocked) {
            blockIfBehind(other, node)
        }

        val groundRank = node.placed.groundRank
        var next = index + 1
        while (next < nodes.size && remainingBackRanks[next] < groundRank) {
            if (nodes[next].placed.backRank < groundRank) {
                blockIfBehind(nodes[next], node)
            }
            next++
        }
    }

    private fun blockIfBehind(other: Node, node: Node) {
        metrics?.let { it.relationChecks++ }
        if (
            other.placed.sortVolume.relationTo(node.placed.sortVolume) ==
            IsoSpatialRelation.BEHIND
        ) {
            other.waiting += node
            node.blockers++
        }
    }

    /** Draws [first] and everything that was only waiting for it. */
    private fun draw(first: Node) {
        ready += first
        while (ready.isNotEmpty()) {
            val node = ready.remove()
            node.drawn = true
            blocked -= node
            ordered += node.placed

            for (waiting in node.waiting) {
                waiting.blockers--
                if (waiting.blockers == 0 && !waiting.drawn) ready += waiting
            }
        }
    }
}

/** Lowest [WorldObjectPrimitive.backRank] from every index to the end. */
internal fun remainingBackRanks(objects: List<WorldObjectPrimitive>): LongArray {
    val ranks = LongArray(objects.size)
    var lowest = Long.MAX_VALUE
    for (index in objects.indices.reversed()) {
        lowest = minOf(lowest, objects[index].backRank)
        ranks[index] = lowest
    }
    return ranks
}
