package com.mefabc24.strata.world

import java.util.Collections

/** Engine-owned reason that a footprint cannot be placed in a world. */
enum class WorldPlacementFailure {
    FOOTPRINT_OUTSIDE_WORLD,
    OCCUPIED_TILE
}

/**
 * Finite grid of ground tiles with overlays, placed objects and entities.
 *
 * The game creates and owns a world. It exists independently of rendering, so it
 * can be used in tests without a graphics context. Coordinates start at zero;
 * [width] and [height] are exclusive limits.
 *
 * A world enforces bounds and occupancy only. Terrain, construction and movement
 * rules belong to the game. It is not thread-safe, and its collections are live
 * views that must not be modified while they are iterated.
 */
@Suppress("unused")
class World(
    val width: Int,
    val height: Int,
    createTile: (x: Int, y: Int) -> Tile
) {
    init {
        require(width > 0 && height > 0)
    }

    private val tiles = Array(height) { y ->
        Array(width) { x -> createTile(x, y) }
    }

    /** Provides ground terrain modification operations. */
    val terrain = TerrainManipulator(this)

    /**
     * Additional terrain layers in rendering order.
     *
     * Null represents an empty overlay cell.
     */
    private val overlayLayers = linkedMapOf<String, Array<Array<Tile?>>>()

    private val hiddenOverlayLayers = mutableSetOf<String>()

    private var nonNullOverlayTileCount = 0

    /** Total number of ground tiles in this world. */
    val groundTileCount: Int
        get() = width * height

    /** Total number of non-empty tiles across every terrain overlay layer. */
    val overlayTileCount: Int
        get() = nonNullOverlayTileCount

    /**
     * Returns overlay identifiers in their rendering order.
     */
    val overlayLayerIds: List<String>
        get() = overlayLayers.keys.toList()

    private val objects = linkedSetOf<PlacedObject>()

    private val entities = linkedSetOf<WorldEntity>()

    /** Total number of currently placed objects. */
    val placedObjectCount: Int
        get() = objects.size

    /** Total number of currently active world entities. */
    val entityCount: Int
        get() = entities.size

    /** Changes whenever an object is placed, removed, or relocated. */
    var objectVersion: Long = 0L
        private set

    /** Changes whenever an entity is added or removed. */
    var entityVersion: Long = 0L
        private set

    private val objectView: Set<PlacedObject> =
        Collections.unmodifiableSet(objects)

    private val entityView: Set<WorldEntity> =
        Collections.unmodifiableSet(entities)

    private val occupiedTiles =
        mutableMapOf<TilePosition, PlacedObject>()

    /**
     * Checks whether a placeable can be placed at the given position.
     */
    fun canPlace(
        placeable: Placeable,
        x: Int,
        y: Int
    ): Boolean {
        return placementFailure(placeable, TilePosition(x, y)) == null
    }

    /**
     * Places an object at the given position.
     *
     * Returns the placed object on success, or null otherwise.
     */
    fun place(
        placeable: Placeable,
        x: Int,
        y: Int
    ): PlacedObject? {
        val placedObject = PlacedObject(
            placeable = placeable,
            x = x,
            y = y
        )

        return if (placeObject(placedObject)) {
            placedObject
        } else {
            null
        }
    }

    /**
     * Checks whether an object can be placed without modifying the world.
     */
    internal fun canPlaceObject(
        placedObject: PlacedObject
    ): Boolean {
        if (placedObject in objects) return false
        return placementFailure(
            placedObject.placeable,
            TilePosition(placedObject.x, placedObject.y)
        ) == null
    }

    /**
     * Returns the first engine-owned placement failure, or null when the
     * footprint is inside the world and unoccupied.
     */
    fun placementFailure(
        placeable: Placeable,
        position: TilePosition
    ): WorldPlacementFailure? {
        val occupied = PlacedObject(
            placeable = placeable,
            x = position.x,
            y = position.y
        ).occupiedTiles()

        if (occupied.any { getTile(it) == null }) {
            return WorldPlacementFailure.FOOTPRINT_OUTSIDE_WORLD
        }
        if (occupied.any { getObjectAt(it) != null }) {
            return WorldPlacementFailure.OCCUPIED_TILE
        }
        return null
    }

    /**
     * Returns the reason [placedObject] cannot move to [position], or null.
     *
     * Its current footprint is ignored, so both areas may overlap. An object
     * that is not in this world reports [WorldPlacementFailure.OCCUPIED_TILE].
     */
    fun relocationFailure(
        placedObject: PlacedObject,
        position: TilePosition
    ): WorldPlacementFailure? {
        if (placedObject !in objects) return WorldPlacementFailure.OCCUPIED_TILE
        val target = PlacedObject(placedObject.placeable, position.x, position.y)
        if (target.occupiedTiles().any { getTile(it) == null }) {
            return WorldPlacementFailure.FOOTPRINT_OUTSIDE_WORLD
        }
        if (target.occupiedTiles().any { tile ->
                getObjectAt(tile)?.let { it !== placedObject } == true
            }
        ) {
            return WorldPlacementFailure.OCCUPIED_TILE
        }
        return null
    }

    /**
     * Moves an existing object to a new placement origin.
     *
     * The object keeps its identity, game data and tint. Returns false without
     * changing anything if [relocationFailure] reports a reason. Game-defined
     * placement rules are not applied.
     */
    fun relocate(
        placedObject: PlacedObject,
        position: TilePosition
    ): Boolean {
        if (relocationFailure(placedObject, position) != null) return false
        if (placedObject.x == position.x && placedObject.y == position.y) return true

        val previousTiles = placedObject.occupiedTiles()
        if (previousTiles.any { occupiedTiles[it] !== placedObject }) return false
        previousTiles.forEach(occupiedTiles::remove)
        placedObject.x = position.x
        placedObject.y = position.y
        placedObject.occupiedTiles().forEach { occupiedTiles[it] = placedObject }
        objectVersion++
        return true
    }

    /**
     * Places an object if its footprint is inside the world and unoccupied.
     */
    internal fun placeObject(
        placedObject: PlacedObject
    ): Boolean {
        if (!canPlaceObject(placedObject)) return false

        for (position in placedObject.occupiedTiles()) {
            occupiedTiles[position] = placedObject
        }

        objects.add(placedObject)
        objectVersion++

        return true
    }

    /**
     * Returns the object occupying the given tile, if any.
     */
    fun getObjectAt(
        x: Int,
        y: Int
    ): PlacedObject? {
        return getObjectAt(TilePosition(x, y))
    }

    fun getObjectAt(
        position: TilePosition
    ): PlacedObject? {
        return occupiedTiles[position]
    }

    /** Returns the ground tile, or null outside this world. */
    fun getTile(position: TilePosition): Tile? {
        return getTile(position.x, position.y)
    }

    /**
     * Visits every ground tile in row-major order.
     */
    fun forEachTile(
        action: (position: TilePosition, tile: Tile) -> Unit
    ) {
        for (y in 0 until height) {
            for (x in 0 until width) {
                action(
                    TilePosition(x, y),
                    tiles[y][x]
                )
            }
        }
    }

    fun canPlace(
        placeable: Placeable,
        position: TilePosition
    ): Boolean {
        return canPlace(
            placeable = placeable,
            x = position.x,
            y = position.y
        )
    }

    fun place(
        placeable: Placeable,
        position: TilePosition
    ): PlacedObject? {
        return place(
            placeable = placeable,
            x = position.x,
            y = position.y
        )
    }

    fun removeAt(
        position: TilePosition
    ): PlacedObject? {
        return removeAt(position.x, position.y)
    }

    /**
     * Returns a read-only live view of all placed objects.
     *
     * Iterate over a copy when objects are placed or removed meanwhile.
     */
    fun getObjects(): Set<PlacedObject> = objectView

    /**
     * Adds an independent entity instance without occupying a world tile.
     *
     * [position] is not checked against the world bounds. The returned runtime
     * object holds the position and movement of [entity].
     */
    fun addEntity(
        entity: Entity,
        position: EntityPosition,
        direction: EntityDirection = EntityDirection.SOUTH_EAST
    ): WorldEntity {
        val worldEntity = WorldEntity(
            entity = entity,
            position = position,
            initialDirection = direction
        )

        entities += worldEntity
        entityVersion++
        return worldEntity
    }

    /** Returns a read-only live view of active world entities. */
    fun getEntities(): Set<WorldEntity> = entityView

    /** Removes an active world entity. */
    fun removeEntity(entity: WorldEntity): Boolean {
        if (!entities.remove(entity)) return false

        entityVersion++
        return true
    }

    /** Advances active entity routes using the supplied frame delta. */
    internal fun updateEntities(
        delta: Float,
        movementEnabled: (WorldEntity) -> Boolean = { true }
    ) {
        entities.forEach { entity ->
            if (movementEnabled(entity)) entity.updateMovement(delta)
        }
    }

    /** Teleports an active entity when its target lies inside this world. */
    fun teleportEntity(entity: WorldEntity, position: EntityPosition): Boolean {
        if (entities.none { it === entity } || getTile(position.tile) == null) return false
        entity.teleport(position)
        return true
    }

    /**
     * Removes a placed object from the world.
     */
    fun remove(
        placedObject: PlacedObject
    ): Boolean {
        return removeObject(placedObject)
    }

    /**
     * Removes a specific placed object from the world.
     *
     * Returns false if the object is not currently placed.
     */
    internal fun removeObject(
        placedObject: PlacedObject
    ): Boolean {
        if (placedObject !in objects) return false

        val positions = placedObject.occupiedTiles()

        if (positions.any { occupiedTiles[it] !== placedObject }) {
            return false
        }

        for (position in positions) {
            occupiedTiles.remove(position)
        }

        objects.remove(placedObject)
        objectVersion++

        return true
    }

    /**
     * Removes the object occupying the given tile.
     */
    fun removeAt(
        x: Int,
        y: Int
    ): PlacedObject? {
        return removeObjectAt(x, y)
    }

    /**
     * Removes the entire object occupying the given tile.
     */
    internal fun removeObjectAt(
        x: Int,
        y: Int
    ): PlacedObject? {
        val placedObject = getObjectAt(x, y) ?: return null

        return if (removeObject(placedObject)) {
            placedObject
        } else {
            null
        }
    }

    /** Returns the ground tile, or null outside this world. */
    fun getTile(x: Int, y: Int): Tile? =
        tiles.getOrNull(y)?.getOrNull(x)

    internal fun setTile(
        x: Int,
        y: Int,
        tile: Tile
    ) {
        require(x in 0 until width && y in 0 until height) {
            "Tile position ($x, $y) is outside the world."
        }

        tiles[y][x] = tile
    }

    /**
     * Adds an empty terrain overlay layer.
     *
     * Layers are rendered in their registration order.
     */
    fun addOverlayLayer(id: String) {
        require(id.isNotBlank()) {
            "Overlay layer ID must not be blank."
        }

        require(id !in overlayLayers) {
            "Overlay layer '$id' already exists."
        }

        overlayLayers[id] = Array(height) {
            arrayOfNulls(width)
        }
    }

    /**
     * Returns whether an overlay layer is shown. New layers are visible.
     *
     * This is the visibility chosen by the game. Debug settings can hide a
     * layer in addition, which this function does not report.
     */
    fun isOverlayLayerVisible(layerId: String): Boolean {
        requireOverlayLayer(layerId)
        return layerId !in hiddenOverlayLayers
    }

    /**
     * Shows or hides an overlay layer.
     *
     * A hidden layer keeps its tiles, can still be edited and returns to the
     * same place in the rendering order. Visibility affects rendering only and
     * is cheap to change.
     *
     * A layer is drawn only while both the game and the debug settings show
     * it. Neither changes the visibility chosen by the other.
     */
    fun setOverlayLayerVisible(layerId: String, visible: Boolean) {
        requireOverlayLayer(layerId)
        if (visible) {
            hiddenOverlayLayers.remove(layerId)
        } else {
            hiddenOverlayLayers.add(layerId)
        }
    }

    /**
     * Returns the tile on an overlay layer, or null if the cell is empty
     * or outside the world.
     */
    fun getOverlayTile(
        layerId: String,
        x: Int,
        y: Int
    ): Tile? {
        val layer = requireOverlayLayer(layerId)

        return layer.getOrNull(y)?.getOrNull(x)
    }

    /**
     * Visits every cell of an overlay layer in row-major order.
     *
     * Empty overlay cells are reported as null.
     */
    fun forEachOverlayTile(
        layerId: String,
        action: (position: TilePosition, tile: Tile?) -> Unit
    ) {
        val layer = requireOverlayLayer(layerId)

        for (y in 0 until height) {
            for (x in 0 until width) {
                action(
                    TilePosition(x, y),
                    layer[y][x]
                )
            }
        }
    }

    /**
     * Returns the tile on an overlay layer at the given position.
     */
    fun getOverlayTile(
        layerId: String,
        position: TilePosition
    ): Tile? {
        return getOverlayTile(
            layerId = layerId,
            x = position.x,
            y = position.y
        )
    }

    /**
     * Sets or clears a tile on an overlay layer.
     *
     * Passing null clears the cell.
     */
    fun setOverlayTile(
        layerId: String,
        x: Int,
        y: Int,
        tile: Tile?
    ) {
        require(x in 0 until width && y in 0 until height) {
            "Tile position ($x, $y) is outside the world."
        }

        val layer = requireOverlayLayer(layerId)
        val previousTile = layer[y][x]
        layer[y][x] = tile

        if (previousTile == null && tile != null) {
            nonNullOverlayTileCount++
        } else if (previousTile != null && tile == null) {
            nonNullOverlayTileCount--
        }
    }

    /**
     * Sets or clears a tile on an overlay layer at the given position.
     */
    fun setOverlayTile(
        layerId: String,
        position: TilePosition,
        tile: Tile?
    ) {
        setOverlayTile(
            layerId = layerId,
            x = position.x,
            y = position.y,
            tile = tile
        )
    }

    /**
     * Returns a registered overlay layer.
     */
    private fun requireOverlayLayer(id: String): Array<Array<Tile?>> {
        return overlayLayers[id]
            ?: throw IllegalArgumentException(
                "Unknown overlay layer '$id'."
            )
    }
}
