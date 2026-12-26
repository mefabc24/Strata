package com.mefabc24.strata.render.order

import com.mefabc24.strata.iso.IsoProjection
import com.mefabc24.strata.render.preview.PlacementPreview
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import com.mefabc24.strata.world.WorldEntity
import kotlin.math.floor

/** One operation in the complete world rendering sequence. */
internal sealed interface WorldRenderItem

/** A normal world visual ordered through the shared isometric depth model. */
internal sealed interface WorldRenderPrimitive :
    WorldRenderItem,
    IsoSortable {
    /**
     * [groundRankOf] the front-most ground cell this visual stands on. It
     * decides between visuals that have no definite relationship.
     */
    val groundRank: Long
}

/**
 * Back-to-front rank of a ground cell: first by its depth row `x + y`, then by
 * `y` within the row. Cells may lie outside the world.
 */
internal fun groundRankOf(x: Int, y: Int): Long =
    ((x.toLong() + y) shl Int.SIZE_BITS) + y

/** A world visual that belongs to a strict render-priority group. */
internal sealed interface PrioritizedWorldRenderPrimitive :
    WorldRenderPrimitive {
    val renderPriority: Int
}

/** One complete authored terrain sprite at its logical world position. */
internal data class TerrainCell(
    val x: Int,
    val y: Int
) : WorldRenderPrimitive {
    override val sortVolume = IsoSortVolume(
        minX = x,
        maxX = x + 1,
        minY = y,
        maxY = y + 1
    )

    override val sortKind: Int = 0
    override val stableSortKey: String = ""
    override val groundRank: Long = groundRankOf(x, y)
}

/** A placed object represented by its complete footprint and support level. */
internal data class WorldObjectPrimitive(
    val placedObject: PlacedObject,
    override val renderPriority: Int = 0
) : PrioritizedWorldRenderPrimitive {
    private val x = placedObject.x
    private val y = placedObject.y
    private val footprint = placedObject.placeable.footprint

    val occupiedTiles: Set<TilePosition> = placedObject.occupiedTiles()

    override val sortVolume = IsoSortVolume(
        minX = occupiedTiles.minOf(TilePosition::x),
        maxX = occupiedTiles.maxOf(TilePosition::x) + 1,
        minY = occupiedTiles.minOf(TilePosition::y),
        maxY = occupiedTiles.maxOf(TilePosition::y) + 1
    )

    override val groundRank: Long =
        occupiedTiles.maxOf { (x, y) -> groundRankOf(x, y) }

    /**
     * Rank of the back corner of [sortVolume]. This object can only be behind
     * visuals with a greater [groundRank].
     */
    val backRank: Long =
        groundRankOf(sortVolume.minX.toInt(), sortVolume.minY.toInt())

    override val sortKind: Int = 2
    override val stableSortKey: String
        get() = placedObject.placeable::class.qualifiedName.orEmpty()

    /** Whether the object still stands where it stood when this was created. */
    fun isCurrent(): Boolean =
        placedObject.x == x &&
                placedObject.y == y &&
                placedObject.placeable.footprint === footprint
}

/** A point-like entity at its continuous ground position. */
internal data class WorldEntityPrimitive(
    val worldEntity: WorldEntity,
    override val renderPriority: Int = 0
) : PrioritizedWorldRenderPrimitive {
    override val sortVolume = worldEntity.position.let { position ->
        IsoSortVolume(
            minX = position.x,
            maxX = position.x,
            minY = position.y,
            maxY = position.y
        )
    }

    override val groundRank: Long = groundRankOf(
        x = floor(sortVolume.minX).toInt(),
        y = floor(sortVolume.minY).toInt()
    )

    override val sortKind: Int = 1
    override val stableSortKey: String
        get() = worldEntity.entity::class.qualifiedName.orEmpty()
}

/** Placement previews intentionally remain outside normal depth ordering. */
internal data class PreviewRenderItem(
    val preview: PlacementPreview
) : WorldRenderItem

/**
 * Cached world-render data that changes only when static world objects change.
 */
internal class StaticWorldRenderPlan(
    private val worldWidth: Int,
    private val worldHeight: Int,
    /** Objects back to front, separated by ascending render priority. */
    val objectGroups: List<OrderedObjectGroup>
) {
    /** All objects back to front. Entities never change this order. */
    val orderedObjects: List<WorldObjectPrimitive> =
        objectGroups.flatMap(OrderedObjectGroup::objects)

    val placedObjects: List<PlacedObject> =
        orderedObjects.map(WorldObjectPrimitive::placedObject)

    /** All ground cells back to front. Only complete plans need them. */
    val terrain: List<TerrainCell> by lazy(LazyThreadSafetyMode.NONE) {
        buildList(worldWidth * worldHeight) {
            for (depth in 0..worldWidth + worldHeight - 2) {
                val firstY = maxOf(0, depth - worldWidth + 1)
                val lastY = minOf(worldHeight - 1, depth)
                for (y in firstY..lastY) {
                    add(TerrainCell(x = depth - y, y = y))
                }
            }
        }
    }

    /** The complete plan of a world without entities. */
    val orderedItems: List<WorldRenderPrimitive> by lazy(LazyThreadSafetyMode.NONE) {
        WorldRenderPlan.withTerrain(terrain, orderedObjects)
    }
}

/** Builds a grid-aware, deterministic world rendering sequence. */
internal object WorldRenderPlan {

    /**
     * Prepares terrain and placed-object ordering.
     *
     * Object-to-object spatial relationships are intentionally calculated here
     * so they can be reused while movable entities change position.
     */
    fun prepareStatic(
        world: World,
        projection: IsoProjection,
        metrics: IsoRenderOrderMetrics? = null,
        objectPriorityFor: (PlacedObject) -> Int = { 0 }
    ): StaticWorldRenderPlan = orderObjects(
        objects = world.getObjects().map { placed ->
            WorldObjectPrimitive(placed, objectPriorityFor(placed))
        },
        world = world,
        projection = projection,
        metrics = metrics
    )

    /**
     * Updates an existing static plan after world objects changed.
     *
     * Returns [previous] if nothing it contains has changed. Otherwise all
     * objects are ordered again, so the result is the same as for a newly
     * prepared plan and never depends on earlier placements. Only the spatial
     * data of unchanged objects is reused.
     */
    fun updateStatic(
        previous: StaticWorldRenderPlan,
        world: World,
        projection: IsoProjection,
        metrics: IsoRenderOrderMetrics? = null,
        objectPriorityFor: (PlacedObject) -> Int = { 0 }
    ): StaticWorldRenderPlan {
        val known = previous.orderedObjects
            .associateBy(WorldObjectPrimitive::placedObject)
        var changed = known.size != world.placedObjectCount

        val objects = world.getObjects().map { placed ->
            val priority = objectPriorityFor(placed)
            val primitive = known[placed]
            if (
                primitive != null &&
                primitive.renderPriority == priority &&
                primitive.isCurrent()
            ) {
                primitive
            } else {
                changed = true
                WorldObjectPrimitive(placed, priority)
            }
        }
        if (!changed) return previous

        return orderObjects(objects, world, projection, metrics)
    }

    private fun orderObjects(
        objects: List<WorldObjectPrimitive>,
        world: World,
        projection: IsoProjection,
        metrics: IsoRenderOrderMetrics?
    ): StaticWorldRenderPlan {
        val depthOrder = IsoRenderOrder.comparator(projection)

        return StaticWorldRenderPlan(
            worldWidth = world.width,
            worldHeight = world.height,
            objectGroups = objects
                .groupBy(WorldObjectPrimitive::renderPriority)
                .toSortedMap()
                .map { (priority, group) ->
                    OrderedObjectGroup(
                        renderPriority = priority,
                        objects = ObjectDepthOrder(group, depthOrder, metrics).resolve()
                    )
                }
        )
    }

    /**
     * Adds the current movable entities to a prepared static world plan.
     *
     * The static order is reused as it is; only the entities are compared with
     * the objects around them.
     */
    fun withEntities(
        staticPlan: StaticWorldRenderPlan,
        world: World,
        projection: IsoProjection,
        metrics: IsoRenderOrderMetrics? = null,
        entityPriorityFor: (WorldEntity) -> Int = { 0 }
    ): List<WorldRenderPrimitive> {
        if (world.getEntities().isEmpty()) {
            return staticPlan.orderedItems
        }

        return withTerrain(
            terrain = staticPlan.terrain,
            visuals = orderVisuals(
                staticPlan = staticPlan,
                world = world,
                projection = projection,
                metrics = metrics,
                entityPriorityFor = entityPriorityFor
            )
        )
    }

    /**
     * Returns all objects and entities back to front, without terrain.
     *
     * This is everything that rendering and picking need. The result does not
     * depend on the camera, so culling cannot change which of two visuals is
     * drawn first.
     */
    fun orderVisuals(
        staticPlan: StaticWorldRenderPlan,
        world: World,
        projection: IsoProjection,
        metrics: IsoRenderOrderMetrics? = null,
        entityPriorityFor: (WorldEntity) -> Int = { 0 }
    ): List<PrioritizedWorldRenderPrimitive> {
        if (world.getEntities().isEmpty()) return staticPlan.orderedObjects

        val entities = EntityInsertion(
            groups = staticPlan.objectGroups,
            depthOrder = IsoRenderOrder.comparator(projection),
            metrics = metrics
        )
        for (entity in world.getEntities()) {
            entities.add(
                WorldEntityPrimitive(
                    worldEntity = entity,
                    renderPriority = entityPriorityFor(entity)
                )
            )
        }
        return entities.resolve()
    }

    /**
     * Lists every ground cell directly before the first visual that stands on
     * it or further to the front.
     *
     * Terrain is always drawn first and takes no part in the ordering. Its
     * position in the calculated plan is diagnostic information.
     */
    fun withTerrain(
        terrain: List<TerrainCell>,
        visuals: List<PrioritizedWorldRenderPrimitive>
    ): List<WorldRenderPrimitive> {
        val items = ArrayList<WorldRenderPrimitive>(terrain.size + visuals.size)
        var next = 0

        for (cell in terrain) {
            while (next < visuals.size && visuals[next].groundRank < cell.groundRank) {
                items += visuals[next++]
            }
            items += cell
        }
        while (next < visuals.size) {
            items += visuals[next++]
        }
        return items
    }

    /**
     * Builds a complete plan without caching.
     *
     * This remains useful for isolated operations such as picking and tests.
     */
    fun create(
        world: World,
        projection: IsoProjection,
        metrics: IsoRenderOrderMetrics? = null,
        objectPriorityFor: (PlacedObject) -> Int = { 0 },
        entityPriorityFor: (WorldEntity) -> Int = { 0 }
    ): List<WorldRenderPrimitive> {
        val staticPlan = prepareStatic(
            world = world,
            projection = projection,
            metrics = metrics,
            objectPriorityFor = objectPriorityFor
        )

        return withEntities(
            staticPlan = staticPlan,
            world = world,
            projection = projection,
            metrics = metrics,
            entityPriorityFor = entityPriorityFor
        )
    }

    /** Appends placement previews after every normal world primitive. */
    fun withPreviews(
        normalItems: List<WorldRenderPrimitive>,
        previews: List<PlacementPreview>
    ): List<WorldRenderItem> {
        if (previews.isEmpty()) return normalItems

        return normalItems +
                previews.map(::PreviewRenderItem)
    }
}
