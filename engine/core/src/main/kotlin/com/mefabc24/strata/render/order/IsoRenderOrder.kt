package com.mefabc24.strata.render.order

import com.mefabc24.strata.iso.IsoProjection

/** Counts the relationships that were checked while ordering visuals. */
internal class IsoRenderOrderMetrics {
    var relationChecks: Int = 0
        internal set
}

/** Deterministic depth order shared by all world visuals. */
internal object IsoRenderOrder {

    /** Orders visuals that have no definite spatial relationship. */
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
