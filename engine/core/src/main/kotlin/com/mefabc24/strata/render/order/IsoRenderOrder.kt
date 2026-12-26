package com.mefabc24.strata.render.order

import com.mefabc24.strata.iso.IsoProjection

/** An explicit ordering rule between two primitive indices. */
internal data class IsoRenderDependency(
    val before: Int,
    val after: Int
)

/** A selected primitive pair whose spatial relationship should be checked. */
internal data class IsoRenderCandidate(
    val first: Int,
    val second: Int
)

/** Structural diagnostics for render-plan complexity tests. */
internal class IsoRenderOrderMetrics {
    var relationChecks: Int = 0
        internal set
}

/** Orders primitives by depth plus explicitly selected spatial candidates. */
internal object IsoRenderOrder {

    /**
     * Resolves spatial candidates into explicit ordering dependencies.
     */
    fun <T : IsoSortable> dependenciesFor(
        items: List<T>,
        relationCandidates: List<IsoRenderCandidate>,
        metrics: IsoRenderOrderMetrics? = null
    ): List<IsoRenderDependency> {
        metrics?.relationChecks = 0

        return buildList {
            for ((firstIndex, secondIndex) in relationCandidates) {
                require(
                    firstIndex in items.indices &&
                            secondIndex in items.indices
                ) {
                    "Render candidates must refer to existing items."
                }

                metrics?.let { it.relationChecks++ }

                when (
                    items[firstIndex].sortVolume.relationTo(
                        items[secondIndex].sortVolume
                    )
                ) {
                    IsoSpatialRelation.BEHIND -> {
                        add(
                            IsoRenderDependency(
                                before = firstIndex,
                                after = secondIndex
                            )
                        )
                    }

                    IsoSpatialRelation.IN_FRONT -> {
                        add(
                            IsoRenderDependency(
                                before = secondIndex,
                                after = firstIndex
                            )
                        )
                    }

                    IsoSpatialRelation.AMBIGUOUS -> Unit
                }
            }
        }
    }

    fun <T : IsoSortable> backToFront(
        items: List<T>,
        projection: IsoProjection,
        relationCandidates: List<IsoRenderCandidate> = emptyList(),
        explicitDependencies: List<IsoRenderDependency> = emptyList(),
        metrics: IsoRenderOrderMetrics? = null
    ): List<T> {
        val dependencies = StableDependencyOrder(
            items = items,
            comparator = comparator(projection)
        )

        for (
        (before, after) in dependenciesFor(
            items = items,
            relationCandidates = relationCandidates,
            metrics = metrics
        )
        ) {
            dependencies.add(
                before = before,
                after = after
            )
        }

        for ((before, after) in explicitDependencies) {
            dependencies.add(before, after)
        }

        return dependencies.resolve()
    }

    /** Depth order of visuals without a definite spatial relationship. */
    internal fun comparator(
        projection: IsoProjection
    ): Comparator<IsoSortable> = Comparator { first, second ->
        val a = first.sortVolume
        val b = second.sortVolume
        var result = b.projectedFrontY(projection)
            .compareTo(a.projectedFrontY(projection))
        if (result == 0) result = a.minY.compareTo(b.minY)
        if (result == 0) result = a.minX.compareTo(b.minX)
        if (result == 0) result = a.maxY.compareTo(b.maxY)
        if (result == 0) result = a.maxX.compareTo(b.maxX)
        if (result == 0) result = first.sortKind.compareTo(second.sortKind)
        if (result == 0) result = first.stableSortKey.compareTo(second.stableSortKey)
        result
    }
}
