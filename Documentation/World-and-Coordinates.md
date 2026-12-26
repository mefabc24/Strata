# World and coordinates

`World` is a finite rectangular container for ground tiles, terrain overlays, placed objects, and movable entities. The game creates and owns it; Strata can register multiple worlds and render one active view.

## Create a world

```kotlin
val world = World(width = 50, height = 50) { x, y ->
    val terrain = if (x in 12..18 && y in 12..18) {
        TerrainType.WATER
    } else {
        TerrainType.LOW_GRASS
    }
    GameTile(terrain)
}
```

`GameTile` and `TerrainType` belong to the game; see [Terrain](Terrain.md). Width and height must be positive. The tile factory is called once for every coordinate, in row-major construction order. Ground cells always contain a `Tile`; `getTile` returns `null` only when a coordinate is outside the finite world.

Register the world after scene creation:

```kotlin
val worldId = WorldId("surface")
strata.worlds.register(
    id = worldId,
    world = world,
    terrainFor = { tile ->
        (tile as GameTile).terrain
    }
)
strata.worlds.activate(worldId)
```

Registration creates a retained isometric view, world input, and placement controller if `placement {}` was configured. Activating another registered world switches presentation without resetting either logical world or its camera. Inactive worlds pause entity simulation by default; see [Screens and multiple worlds](Screens-and-Worlds.md) for lifecycle and ownership rules.

## Discrete and continuous positions

`TilePosition(x: Int, y: Int)` is a discrete logical grid coordinate. It may describe a coordinate outside the world; use `world.contains(position)` or `world.getTile(position) != null` when bounds matter.

`EntityPosition(x: Float, y: Float)` is continuous logical tile space. Integer coordinates lie on tile boundaries, so the center of tile `(x, y)` is `(x + 0.5f, y + 0.5f)`:

```kotlin
val tile = TilePosition(4, 7)
val center = EntityPosition.centerOf(tile) // (4.5, 7.5)
val containingTile = center.tile           // TilePosition(4, 7)
```

`EntityPosition.tile` floors each coordinate. This also matters for negative positions: `-0.1f` belongs to tile `-1`, not tile `0`. Coordinates must be finite.

`World.addEntity` does not enforce world bounds. This permits continuous off-world state, but game code must keep entities inside the desired area. Pathfinding, by comparison, requires its start and goal inside the world.

## The isometric plane

Logical axes remain an ordinary square grid even though they appear diagonally:

```mermaid
flowchart TD
    NW[decreasing x<br/>NORTH_WEST] --- C[tile center]
    C --- SE[increasing x<br/>SOUTH_EAST]
    NE[decreasing y<br/>NORTH_EAST] --- C
    C --- SW[increasing y<br/>SOUTH_WEST]
```

Increasing `x` projects down-right; increasing `y` projects down-left. Strata uses a 2:1 diamond top face: the face width is `TileGeometry.width`, and face height is always half that width. `TileGeometry.height` is the full logical terrain sprite height and must be at least the face height.

Terrain is logically flat: positions have no height, and neither tiles nor objects can be stacked.

Screen coordinates are window/input pixels. World coordinates are the orthographic camera's projected drawing plane. Logical tile coordinates are the square-grid values described above. `IsoWorldView.pickGrid` handles screen → world → logical-grid conversion. `pickTile` adds the finite-world bounds check.

## Convert between tiles, world, and screen

| Space | Origin and axes | Unit |
| --- | --- | --- |
| Tile space | corner of tile `(0, 0)`; see above | tiles; centers at `.5` |
| World plane | same corner; X right, **Y up** | world units, as used for sprite sizes |
| Screen | top left of the window; X right, **Y down** | pixels, as reported by `Gdx.input` |

The view converts between them:

```kotlin
val view = strata.view

view.tileToWorld(4.5f, 7.5f)              // tile space -> world plane
view.tileCenterWorld(TilePosition(4, 7))  // the same point
view.objectCenterWorld(placed)            // ground center of the footprint
view.entityWorld(entity)                  // ground position of an entity
view.objectSpriteBounds(placed)           // drawn rectangle on the world plane
view.worldToScreen(point)                 // world plane -> screen
view.screenToWorld(screenX, screenY)      // screen -> world plane
```

`worldToScreen` is the exact inverse of `screenToWorld` and uses the same screen convention as `Gdx.input` and input callbacks. It is not the bottom-left convention of libGDX's `Camera.project`.

Which position to use as an anchor depends on the purpose:

| Function | Position | Changes with the sprite |
| --- | --- | --- |
| `objectCenterWorld` | Ground center of the footprint; for irregular footprints the center of their bounding rectangle | No |
| `entityWorld` | Ground position of the entity, before sprite offsets | No |
| `objectSpriteBounds`, `entitySpriteBounds` | Rectangle of the complete current sprite including transparent pixels; `x` and `y` are its bottom left corner | Yes |

The sprite bounds follow the active state and animation frame, and are `null` for types without a registered visual.

Conversions to and from the screen use the current camera, so they include zoom and viewport mode. The results are valid until the camera moves, zooms, or is resized; UI that follows the world projects its position in every frame. See [world-anchored UI](UI.md#world-anchored-ui) for the conversion to Scene2D coordinates. `screenToWorld` and `pickGrid` fail while the window is minimized, whereas `pickTile`, `pickObject`, and `pickEntity` return `null`.

Each function returns a new object by default. The variants with a `result` parameter write into the given object, return it, and avoid allocations. `worldToScreen` accepts the same vector as input and result. Results are never shared with the view.

`IsoProjection` contains the pure tile calculations behind these functions, without a camera. Its conversions are useful in tools or tests that have no view. It must be created with the tile geometry configured in `rendering {}`; in a running game, use the view instead.

## Queries

All queries are available on `World` itself or as extensions in `com.mefabc24.strata.world`. None of them applies terrain rules, object rules, or movement rules of the game.

### Tiles and areas

```kotlin
world.getTile(3, 4)
world.contains(TilePosition(3, 4))
world.neighbors(TilePosition(3, 4))
world.neighbors(TilePosition(3, 4), includeDiagonals = true)
world.positionsIn(0..5, 0..5)
world.forEachTile { position, tile -> /* ... */ }
```

`getTile` returns `null` outside the world. `neighbors` requires an in-world origin and returns only in-world positions. It defaults to four edge-connected neighbors. `positionsIn` clips the requested rectangle to world bounds.

`TileArea.between(start, end)` describes the inclusive rectangle between two corners in any order, such as the start and end of a drag. It is independent of a world and does not clip:

```kotlin
val area = TileArea.between(dragStart, dragEnd)
val inside = area.filter(world::contains)
val size = "${area.maxX - area.minX + 1} x ${area.maxY - area.minY + 1}"
```

[Overlay layers](Terrain.md#overlay-layers) have their own functions, such as `getOverlayTile` and `forEachOverlayTile`.

### Objects

```kotlin
world.isOccupied(TilePosition(5, 5))        // any object on this tile?
world.getObjectAt(5, 5)                     // the object, or null
world.objectsIn(0..9, 0..9)                 // distinct objects touching the area
world.getObjects()                          // all objects
world.getObjects().filter { it.placeable is House }
```

`objectsIn` includes objects that are only partly inside the area.

### Entities

`getEntities()` returns all entities. Entities do not occupy tiles, and there is no spatial index for them. Filter by position where needed:

```kotlin
val onTile = world.getEntities().filter { it.currentTile == tile }

val nearest = world.getEntities().minByOrNull { entity ->
    val dx = entity.position.x - center.x
    val dy = entity.position.y - center.y
    dx * dx + dy * dy
}
```

This visits every entity. A game with many entities and frequent queries should maintain its own index.

## Change the world at runtime

| Change | Function |
| --- | --- |
| Ground tiles | `world.terrain.setTile`, `world.terrain.fill` |
| Overlay layers | `addOverlayLayer`, `setOverlayTile`, `setOverlayLayerVisible` |
| Objects | `place`, `relocate`, `remove`, `removeAt` |
| Entities | `addEntity`, `removeEntity`, `teleportEntity`, and the functions of `WorldEntity` |

Changes are visible in the next frame; no view has to be refreshed. The world has a fixed size and cannot be resized.

`getObjects()` and `getEntities()` are live views, not snapshots. Changing the world while iterating over them throws a `ConcurrentModificationException`; iterate over a copy instead:

```kotlin
for (placed in world.getObjects().toList()) {
    if (isDestroyed(placed)) world.remove(placed)
}
```

`objectVersion` changes whenever an object is placed, removed, or relocated, and `entityVersion` whenever an entity is added or removed. Compare them with the last seen values to update derived data only when necessary. Terrain changes, tints, and entity movement have no version.

`World` is not thread-safe. Change it on the rendering thread.

## Bounds

The camera derives bounds from the finite world, configured padding, logical tile geometry, and the maximum terrain sprite height. Logical grid picking can still return coordinates beyond those bounds when the cursor projects there; this is useful for finishing drag interactions outside the world.

See [Terrain](Terrain.md), [Objects](Objects.md), [Entities](Entities.md), [UI](UI.md), and [Input and Picking](Input-and-Picking.md).
