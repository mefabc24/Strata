# Rendering

Strata renders authored terrain, placed objects, entities, placement previews, optional debug overlays, and UI. Game code configures geometry and visual metadata; it does not need to call renderer internals.

## Tile geometry

```kotlin
rendering {
    tileGeometry {
        width = 64f
        height = 64f
    }
}
```

`TileGeometry.width` is the world-unit width of the diamond top face. Strata uses a fixed 2:1 face, so its height is `width / 2`. `TileGeometry.height` is the full logical terrain height and must be at least the face height.

For example, a 64×64 tile image with a 64×32 top face and 32 pixels of front sides matches `width = 64f` and `height = 64f`. Flat art of 64×32 pixels needs `height = 32f`; with a larger height it would be drawn too low, because sprites are aligned at the bottom.

Terrain textures scale uniformly so their pixel width equals the configured tile width. Their bottom aligns with the logical terrain rectangle. Pixels taller than the logical height extend upward without moving the top face or the ground-contact anchor.

`maxTerrainSpriteHeight` defaults to `null`; scene attachment calculates it from every prepared terrain frame at the configured tile width. Set it explicitly only when the automatic bound is unsuitable. It must be positive. The value affects culling and world/camera bounds, not sprite scaling.

## Object anchoring and sizing

Objects derive a rectangular span from the minimum/maximum coordinates in `occupiedTiles()`. Their sprite is centered horizontally over that span and bottom-aligned to its front ground anchor.

With no per-type `width`, object width defaults to the projected footprint span. With no `height`, height preserves the active frame's aspect ratio from the resolved width. Explicit `width` and `height` are world units; `scale` multiplies the result. Type-specific offsets are then added to scene-wide object offsets:

```kotlin
registrations {
    objects {
        register<Villa>("villa.png", factory = ::Villa) {
            offsetX = -6f
            offsetY = -16f
            scale = 1f
        }
    }
}

rendering {
    objects {
        offsetX = 0f
        offsetY = 1f
    }
}
```

Offsets and visual size affect drawing, sprite bounds debugging, and sprite-alpha picking. They do not change occupied tiles.

## Entity anchoring and sizing

Entity sprites are bottom-center anchored at the projection of their continuous `EntityPosition`. Without an explicit width, the texture's pixel width is used as world units; absent height preserves aspect ratio from that width. `width`, `height`, `scale`, `offsetX`, and `offsetY` are configured per entity type.

Because object and entity defaults differ, set explicit world-unit dimensions when art pixel sizes do not already match the desired scale.

## Layers and order

A frame is drawn in this order:

1. Ground terrain and visible overlay layers
2. Placed objects and entities, sorted together by depth
3. Placement previews
4. Diagnostics of the developer tools
5. Screen UI, then the developer UI

Strata renders visible terrain first, walking isometric depth rows. For each terrain cell it draws the ground and then the overlay layers in `World.overlayLayerIds` order. Terrain is a flat base pass; even when authored terrain art extends above its logical height, it is not depth-interleaved with objects or entities.

After the terrain pass, placed objects and entities are drawn from back to front. The order follows from logical positions: placed objects count with the extents of their footprint, entities as a point at their continuous position. Sprites do not influence it. Art that overhangs its footprint, such as a tall tower or a wide roof, covers everything behind the object and is covered by everything in front of it.

The order is deterministic and does not depend on the camera: culling skips sprites outside the view but never changes which of two sprites is drawn first. Picking uses the same order. The ordering helpers are internal and not a game API.

Two consequences are worth planning for:

- **Irregular footprints sort as rectangles.** An L- or U-shaped object is ordered by the bounding rectangle of its footprint. Something that stands in the notch can therefore be drawn in front of or behind the whole object, but not between its parts. If this is visible, split the shape into several rectangular objects.
- **Entities are points.** A large entity next to an object is drawn completely in front of it or behind it, depending on its ground position. Entities at a tile center beside a building sort correctly; entities that walk through occupied tiles can appear inside the sprite.

Object and entity sprite settings expose `renderPriority`, which defaults to `0`. Lower priority groups render before higher groups, even when their spatial relationship would imply the reverse. Spatial ordering remains intact inside one priority group. Use priorities for intentional categories such as ground-hugging road objects; use normal footprint/position sorting within a category.

```kotlin
register<Road>("road.png", factory = ::Road) {
    renderPriority = -1
}
```

`PlacedObject.tint` colors a single object without changing its order; see [Objects](Objects.md#tint). Lighting is applied on top of it.

The priority belongs to the registration. It cannot differ between instances or visual states, and it cannot be changed at runtime.

Placement previews render after normal objects and entities, in the order supplied by the placement controller. A preview behind a building is therefore visible in front of it. Previews use the selected object's active visual and tint it with the valid/invalid `PlacementPreviewStyle` color. Animation frame resolution occurs during the render using scene time, game state, and entity direction.

The debug grid may appear above objects or be followed by a redraw of objects/entities/previews for `BELOW_OBJECTS`. Object/entity diagnostics render after the normal world and grid. UI always renders after the world.

## Lighting

Scene lighting is disabled by default, leaving world colors unchanged. When enabled, ambient light and up to 16 point lights shade world sprites. Configure initial values in `lighting {}` and mutate the same live object through `strata.lighting`:

```kotlin
strata.lighting.enabled = true
val torch = strata.lighting.addPointLight(
    position = EntityPosition(10.5f, 8.5f),
    radius = 4f,
    intensity = 1f,
    color = Color(1f, 0.7f, 0.35f, 1f)
)

torch.position = movingEntity.position
torch.enabled = false
```

Point-light position and radius use logical tile-space units. Radius must be finite and positive; ambient and point intensity must be finite and non-negative. Colors are defensively copied. `remove(light)` and `clearPointLights()` manage the scene-owned list.

## Performance

Different parts of a frame grow with different things:

| Work | Grows with |
| --- | --- |
| Terrain and overlays | Visible tiles and visible layers, not the size of the world |
| Drawing objects and entities | Visible sprites |
| Resolving visuals and culling | All objects and entities of the active world, in every frame |
| Ordering entities | All entities, in every frame |
| Ordering objects | All objects, but only in frames after one was placed, relocated, or removed |

For games this means:

- Avoid changing objects continuously. A change orders all objects again in the next frame, whether one or a hundred objects changed, so apply related changes in the same frame. Tint, visual state, and terrain changes do not affect the order.
- Keep `stateFor` and `terrainFor` cheap and free of allocations. `stateFor` runs for every object and entity at least once per frame, including those outside the view; `terrainFor` runs for every visible tile.
- Return a stored `Footprint` from `Placeable`. A new instance in every call counts as a changed object whenever the order is updated.
- Use entities for things that move and objects for things that stay.
- Pack sprites that are visible together into one [atlas](../engine/tools/README.md). Every change of texture starts a new draw call.
- Sprite picking and `objectsIn`-like queries are meant for single interactions, not for every object in every frame.

`strata.view.renderStats` describes the latest frame:

| Property | Meaning |
| --- | --- |
| `cpuRenderMs` | CPU time for ordering and submitting the world, without UI and without waiting for the GPU |
| `staticPlanMs`, `staticPlanUpdates` | Time for ordering objects, and whether it was necessary; both are zero in frames without changes |
| `staticPlanRelationChecks` | Comparisons made while ordering objects |
| `dynamicPlanMs` | Time for inserting entities |
| `drawCalls` | Submitted batches of the world; more textures mean more batches |
| `terrainChecked`, `terrainDrawn` | Visited and drawn terrain cells, split into ground and overlays by further properties |
| `objectsChecked`, `objectsDrawn`, `objectsTotal` | The same for objects; `entities...` exist as well |

`RenderStats` is one reused instance. Copy the values to compare frames. The [Performance overlay and history](Debugging.md#performance-output) display the same numbers. Developer diagnostics for picking, render order, and culling collect additional data in every frame, so switch them off while measuring.

Costs depend on hardware, art, and world content. Measure your own scenes; for comparing engine versions, use the [render benchmark](../engine/desktop/src/benchmark/README.md).

## Authoring implications

- Terrain picking uses the logical diamond, independent of transparent texture pixels or tall art.
- Object/entity sprite picking uses the final rendered rectangle and active-frame alpha mask.
- Atlas regions for world visuals must be unrotated and untrimmed.
- Irregular footprints use their bounding rectangle for depth sorting, default sprite width, and anchoring. Occupancy uses the exact tiles.
- Object visual settings never alter collision/occupancy; entity visuals never create a footprint.
- Render priority is a strict group override; it should not be used to repair incorrect sprite anchors or footprints.

See [Assets](Assets.md), [Visuals and Animation](Visuals-and-Animation.md), and [Debugging](Debugging.md).
