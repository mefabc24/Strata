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
    val occupiedTiles: Set<TilePosition> = placedObject.occupiedTiles()

    val isSingleTile: Boolean =
        occupiedTiles.size == 1

    override val sortVolume = IsoSortVolume(
        minX = occupiedTiles.minOf(TilePosition::x),
        maxX = occupiedTiles.maxOf(TilePosition::x) + 1,
        minY = occupiedTiles.minOf(TilePosition::y),
        maxY = occupiedTiles.maxOf(TilePosition::y) + 1
    )

    override val groundRank: Long =
        occupiedTiles.maxOf { (x, y) -> groundRankOf(x, y) }

    /**
     * Rank of the back corner of [sortVolume]. An object can only be behind
     * visuals that reach further to the front than this corner.
     */
    val backRank: Long =
        groundRankOf(sortVolume.minX.toInt(), sortVolume.minY.toInt())

    override val sortKind: Int = 2
    override val stableSortKey: String
        get() = placedObject.placeable::class.qualifiedName.orEmpty()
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
    val orderedItems: List<WorldRenderPrimitive>,
    val objects: Set<PlacedObject>
) {
    /** All ground cells back to front. */
    val terrain: List<TerrainCell> =
        orderedItems.filterIsInstance<TerrainCell>()

    /** All objects back to front. Entities never change this order. */
    val orderedObjects: List<WorldObjectPrimitive> =
        orderedItems.filterIsInstance<WorldObjectPrimitive>()

    /** [orderedObjects] separated by ascending render priority. */
    val objectGroups: List<OrderedObjectGroup> = orderedObjects
        .groupBy(WorldObjectPrimitive::renderPriority)
        .map { (priority, objects) -> OrderedObjectGroup(priority, objects) }

    val placedObjects: List<PlacedObject> =
        orderedObjects.map(WorldObjectPrimitive::placedObject)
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
    ): StaticWorldRenderPlan {
        val items = mutableListOf<WorldRenderPrimitive>()
        val terrainIndexByCell =
            IntArray(world.width * world.height) { -1 }

        val explicitDependencies =
            mutableListOf<IsoRenderDependency>()

        for (depth in 0 until world.width + world.height - 1) {
            val minX = maxOf(0, depth - world.height + 1)
            val maxX = minOf(world.width - 1, depth)

            for (x in minX..maxX) {
                val y = depth - x

                world.getTile(x, y) ?: continue

                val cellIndex = items.size

                items += TerrainCell(
                    x = x,
                    y = y
                )

                terrainIndexByCell[
                    y * world.width + x
                ] = cellIndex
            }
        }

        val objectIndices = mutableListOf<Int>()

        for (placed in world.getObjects()) {
            val objectIndex = items.size
            val primitive = WorldObjectPrimitive(
                placedObject = placed,
                renderPriority = objectPriorityFor(placed)
            )

            items += primitive
            objectIndices += objectIndex

            for ((x, y) in primitive.occupiedTiles) {
                val cellIndex =
                    y * world.width + x

                val terrainIndex =
                    terrainIndexByCell[cellIndex]

                if (terrainIndex >= 0) {
                    explicitDependencies +=
                        IsoRenderDependency(
                            before = terrainIndex,
                            after = objectIndex
                        )
                }
            }
        }

        val objectCandidates =
            buildObjectRelationCandidates(
                items = items,
                objectIndices = objectIndices
            )

        val objectDependencies =
            IsoRenderOrder.dependenciesFor(
                items = items,
                relationCandidates = objectCandidates,
                metrics = metrics
            )

        val dependencies =
            explicitDependencies + objectDependencies

        val spatiallyOrderedItems =
            IsoRenderOrder.backToFront(
                items = items,
                projection = projection,
                explicitDependencies = dependencies
            )

        val orderedItems = orderPriorityGroups(spatiallyOrderedItems)

        return StaticWorldRenderPlan(
            orderedItems = orderedItems,
            objects = world.getObjects().toSet()
        )
    }

    private fun buildObjectRelationCandidates(
        items: List<WorldRenderPrimitive>,
        objectIndices: List<Int>
    ): List<IsoRenderCandidate> {
        val complexPositions = objectIndices.indices.filterNot { position ->
            (items[objectIndices[position]] as WorldObjectPrimitive).isSingleTile
        }

        if (complexPositions.isEmpty()) {
            return emptyList()
        }

        return buildList {
            for (firstPosition in complexPositions) {
                val firstIndex = objectIndices[firstPosition]

                for (secondPosition in objectIndices.indices) {
                    if (secondPosition == firstPosition) {
                        continue
                    }

                    val secondIndex = objectIndices[secondPosition]
                    val second =
                        items[secondIndex] as WorldObjectPrimitive

                    if (
                        second.renderPriority !=
                        (items[firstIndex] as WorldObjectPrimitive).renderPriority
                    ) {
                        continue
                    }

                    /*
                     * Complex-to-complex pairs are emitted only once.
                     * Single-to-single pairs need no explicit relation.
                     */
                    if (
                        !second.isSingleTile &&
                        secondPosition < firstPosition
                    ) {
                        continue
                    }

                    add(
                        IsoRenderCandidate(
                            first = firstIndex,
                            second = secondIndex
                        )
                    )
                }
            }
        }
    }

    /**
     * Updates an existing static plan after world objects changed.
     *
     * Relocated objects require a complete rebuild because primitives snapshot
     * their footprints and the dependency graph is derived from those snapshots.
     *
     * Existing static ordering is preserved whenever new objects can be inserted
     * without reordering previous objects. If that is not possible, a complete
     * rebuild is used as a correctness fallback.
     */
    fun updateStatic(
        previous: StaticWorldRenderPlan,
        world: World,
        projection: IsoProjection,
        metrics: IsoRenderOrderMetrics? = null,
        objectPriorityFor: (PlacedObject) -> Int = { 0 }
    ): StaticWorldRenderPlan {
        metrics?.relationChecks = 0

        val currentObjects = world.getObjects()

        val hasRelocatedObject = previous.orderedItems.any { item ->
            item is WorldObjectPrimitive &&
                    item.placedObject in currentObjects &&
                    item.occupiedTiles != item.placedObject.occupiedTiles()
        }

        if (hasRelocatedObject) {
            return prepareStatic(
                world = world,
                projection = projection,
                metrics = metrics,
                objectPriorityFor = objectPriorityFor
            )
        }

        val removedObjects =
            previous.objects.filterNot(currentObjects::contains)

        val addedObjects =
            currentObjects.filterNot(previous.objects::contains)

        if (
            removedObjects.isEmpty() &&
            addedObjects.isEmpty()
        ) {
            return previous
        }

        val removedSet = removedObjects.toSet()

        val baseItems = previous.orderedItems
            .filterNot { item ->
                item is WorldObjectPrimitive &&
                        item.placedObject in removedSet
            }

        /*
         * Removal only needs the previous order with the removed objects filtered
         * out. No spatial relationships need to be recalculated.
         */
        if (addedObjects.isEmpty()) {
            return StaticWorldRenderPlan(
                orderedItems = baseItems,
                objects = currentObjects.toSet()
            )
        }

        val baseTerrainIndexByCell =
            IntArray(world.width * world.height) { -1 }

        val baseObjectIndices =
            mutableListOf<Int>()

        val baseComplexObjectIndices =
            mutableListOf<Int>()

        for ((index, item) in baseItems.withIndex()) {
            when (item) {
                is TerrainCell -> {
                    baseTerrainIndexByCell[
                        item.y * world.width + item.x
                    ] = index
                }

                is WorldObjectPrimitive -> {
                    baseObjectIndices += index

                    if (!item.isSingleTile) {
                        baseComplexObjectIndices += index
                    }
                }

                is WorldEntityPrimitive -> {
                    error(
                        "Static world render plans must not contain entities."
                    )
                }
            }
        }

        val addedPrimitives = addedObjects.map { placed ->
            WorldObjectPrimitive(
                placedObject = placed,
                renderPriority = objectPriorityFor(placed)
            )
        }

        val items = ArrayList<WorldRenderPrimitive>(
            baseItems.size + addedPrimitives.size
        )

        items.addAll(baseItems)
        items.addAll(addedPrimitives)

        val order = StableDependencyOrder(
            items = items,
            comparator =
                IsoRenderOrder.comparator(
                    projection
                )
        )

        /*
         * The previous static plan is already valid.
         *
         * Preserve its complete order with a linear dependency chain instead of
         * reconstructing relationships between existing objects.
         */
        for (index in 0 until baseItems.lastIndex) {
            order.add(
                before = index,
                after = index + 1
            )
        }

        /*
         * Relate every new object to the already ordered static world.
         *
         * Because the base items form a total chain, only the nearest required
         * predecessor and successor need to become explicit dependencies.
         */
        for ((offset, primitive) in addedPrimitives.withIndex()) {
            val primitiveIndex =
                baseItems.size + offset

            var lastRequiredBefore = -1
            var firstRequiredAfter = baseItems.size

            for ((x, y) in primitive.occupiedTiles) {
                val cellIndex =
                    y * world.width + x

                val terrainIndex =
                    baseTerrainIndexByCell[cellIndex]

                if (terrainIndex >= 0) {
                    lastRequiredBefore =
                        maxOf(
                            lastRequiredBefore,
                            terrainIndex
                        )
                }
            }

            val relationIndices =
                if (primitive.isSingleTile) {
                    baseComplexObjectIndices
                } else {
                    baseObjectIndices
                }

            for (objectIndex in relationIndices) {
                val existing =
                    items[objectIndex] as WorldObjectPrimitive

                if (existing.renderPriority != primitive.renderPriority) {
                    continue
                }

                metrics?.let {
                    it.relationChecks++
                }

                when (
                    existing.sortVolume.relationTo(
                        primitive.sortVolume
                    )
                ) {
                    IsoSpatialRelation.BEHIND -> {
                        lastRequiredBefore =
                            maxOf(
                                lastRequiredBefore,
                                objectIndex
                            )
                    }

                    IsoSpatialRelation.IN_FRONT -> {
                        firstRequiredAfter =
                            minOf(
                                firstRequiredAfter,
                                objectIndex
                            )
                    }

                    IsoSpatialRelation.AMBIGUOUS -> Unit
                }
            }

            /*
             * The new object would require the already valid base order to change.
             * Preserve correctness by falling back to a complete rebuild.
             */
            if (
                lastRequiredBefore >=
                firstRequiredAfter
            ) {
                return prepareStatic(
                    world = world,
                    projection = projection,
                    metrics = metrics,
                    objectPriorityFor = objectPriorityFor
                )
            }

            if (lastRequiredBefore >= 0) {
                order.add(
                    before = lastRequiredBefore,
                    after = primitiveIndex
                )
            }

            if (firstRequiredAfter < baseItems.size) {
                order.add(
                    before = primitiveIndex,
                    after = firstRequiredAfter
                )
            }
        }

        val complexAddedPositions =
            addedPrimitives.indices.filter { position ->
                !addedPrimitives[position].isSingleTile
            }

        for (firstPosition in complexAddedPositions) {
            val firstPrimitive =
                addedPrimitives[firstPosition]

            val firstIndex =
                baseItems.size + firstPosition

            for (secondPosition in addedPrimitives.indices) {
                if (secondPosition == firstPosition) {
                    continue
                }

                val secondPrimitive =
                    addedPrimitives[secondPosition]

                if (
                    secondPrimitive.renderPriority !=
                    firstPrimitive.renderPriority
                ) {
                    continue
                }

                /*
                 * Complex-to-complex pairs are evaluated only once.
                 * Single-to-single pairs rely on the normal deterministic comparator.
                 */
                if (
                    !secondPrimitive.isSingleTile &&
                    secondPosition < firstPosition
                ) {
                    continue
                }

                val secondIndex =
                    baseItems.size + secondPosition

                metrics?.let {
                    it.relationChecks++
                }

                when (
                    firstPrimitive.sortVolume.relationTo(
                        secondPrimitive.sortVolume
                    )
                ) {
                    IsoSpatialRelation.BEHIND -> {
                        order.add(
                            before = firstIndex,
                            after = secondIndex
                        )
                    }

                    IsoSpatialRelation.IN_FRONT -> {
                        order.add(
                            before = secondIndex,
                            after = firstIndex
                        )
                    }

                    IsoSpatialRelation.AMBIGUOUS -> Unit
                }
            }
        }

        val orderedItems = orderPriorityGroups(order.resolve())

        return StaticWorldRenderPlan(
            orderedItems = orderedItems,
            objects = currentObjects.toSet()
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
        metrics?.relationChecks = 0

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
        val staticMetrics =
            metrics?.let { IsoRenderOrderMetrics() }

        val staticPlan = prepareStatic(
            world = world,
            projection = projection,
            metrics = staticMetrics,
            objectPriorityFor = objectPriorityFor
        )

        if (world.getEntities().isEmpty()) {
            metrics?.relationChecks =
                staticMetrics?.relationChecks ?: 0

            return staticPlan.orderedItems
        }

        val dynamicMetrics =
            metrics?.let { IsoRenderOrderMetrics() }

        val result = withEntities(
            staticPlan = staticPlan,
            world = world,
            projection = projection,
            metrics = dynamicMetrics,
            entityPriorityFor = entityPriorityFor
        )

        metrics?.relationChecks =
            (staticMetrics?.relationChecks ?: 0) +
                    (dynamicMetrics?.relationChecks ?: 0)

        return result
    }

    /**
     * Keeps terrain in its existing structural positions while making the
     * object/entity subsequence strictly ordered by priority. The stable group
     * ordering preserves the already-resolved spatial order inside each group.
     */
    private fun orderPriorityGroups(
        items: List<WorldRenderPrimitive>
    ): List<WorldRenderPrimitive> {
        val visuals = items.filterIsInstance<PrioritizedWorldRenderPrimitive>()

        if (
            visuals.size < 2 ||
            visuals.all { it.renderPriority == visuals.first().renderPriority }
        ) {
            return items
        }

        val orderedVisuals = visuals
            .groupBy(PrioritizedWorldRenderPrimitive::renderPriority)
            .toSortedMap()
            .values
            .flatten()
            .iterator()

        return items.map { item ->
            if (item is PrioritizedWorldRenderPrimitive) {
                orderedVisuals.next()
            } else {
                item
            }
        }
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
