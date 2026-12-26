package com.mefabc24.strata.render.`object`

import com.mefabc24.strata.iso.IsoProjection
import com.mefabc24.strata.render.order.IsoRenderOrder
import com.mefabc24.strata.render.order.ObjectDepthOrder
import com.mefabc24.strata.render.order.WorldObjectPrimitive
import com.mefabc24.strata.world.PlacedObject

/** Adapts object-only consumers to the shared isometric render ordering. */
internal object IsoObjectOrdering {

    fun backToFront(
        objects: Collection<PlacedObject>,
        projection: IsoProjection
    ): List<PlacedObject> =
        ObjectDepthOrder(
            objects = objects.map { placed -> WorldObjectPrimitive(placed) },
            depthOrder = IsoRenderOrder.comparator(projection)
        )
            .resolve()
            .map(WorldObjectPrimitive::placedObject)
}
