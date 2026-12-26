package com.mefabc24.strata.render

/**
 * Collects rendering statistics for the most recent frame.
 *
 * The view updates one instance in every frame. Copy values to compare frames.
 * "Checked" counts candidates before culling, "drawn" counts drawn sprites.
 */
class RenderStats {

    var terrainChecked = 0
        internal set

    var terrainDrawn = 0
        internal set

    /** Number of ground terrain sprites drawn during the frame. */
    var groundTerrainDrawn = 0
        internal set

    /** Number of overlay terrain sprites drawn during the frame. */
    var overlayTerrainDrawn = 0
        internal set

    /** Total number of ground terrain tiles in the rendered world. */
    var groundTerrainTotal = 0
        internal set

    /** Total number of non-empty overlay terrain tiles in the rendered world. */
    var overlayTerrainTotal = 0
        internal set

    var objectsChecked = 0
        internal set

    var objectsDrawn = 0
        internal set

    /** Total number of placed objects in the rendered world. */
    var objectsTotal = 0
        internal set

    var entitiesChecked = 0
        internal set

    var entitiesDrawn = 0
        internal set

    /** Total number of active world entities in the rendered world. */
    var entitiesTotal = 0
        internal set

    /** Number of drawn object placement previews. */
    var previewsDrawn = 0
        internal set

    /** Batches submitted for the world, without UI. */
    var drawCalls = 0
        internal set

    /** CPU time for ordering and submitting the world, without UI or GPU time. */
    var cpuRenderMs = 0.0
        internal set

    /** Time spent ordering placed objects. Zero while no object changed. */
    var staticPlanMs = 0.0
        internal set

    /** Number of times placed objects were ordered during the frame. */
    var staticPlanUpdates = 0
        internal set

    /** Time spent inserting entities into the object order. */
    var dynamicPlanMs = 0.0
        internal set

    /** Number of comparisons made while ordering placed objects. */
    var staticPlanRelationChecks = 0
        internal set

    internal fun reset() {
        terrainChecked = 0
        terrainDrawn = 0
        groundTerrainDrawn = 0
        overlayTerrainDrawn = 0
        groundTerrainTotal = 0
        overlayTerrainTotal = 0
        objectsChecked = 0
        objectsDrawn = 0
        objectsTotal = 0
        entitiesChecked = 0
        entitiesDrawn = 0
        entitiesTotal = 0
        previewsDrawn = 0
        drawCalls = 0
        cpuRenderMs = 0.0
        staticPlanMs = 0.0
        staticPlanUpdates = 0
        dynamicPlanMs = 0.0
        staticPlanRelationChecks = 0
    }
}
