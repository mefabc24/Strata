# Entities

Entities are independent movable values. The game supplies an `Entity`; `World.addEntity` wraps it in a `WorldEntity` containing engine-owned spatial state.

```kotlin
class Wolf : Entity

val runtimeWolf = world.addEntity(
    entity = Wolf(),
    position = EntityPosition.centerOf(TilePosition(8, 6)),
    direction = EntityDirection.SOUTH_EAST
)
```

`Entity` is identity/data and may contain any game fields. `WorldEntity` owns:

- continuous `position` and derived `currentTile`;
- current `direction`;
- route state exposed by `isMoving` and nullable `movementSpeed`;
- snapshot lists `remainingWaypoints` and `remainingPath`.

The initial direction defaults to `SOUTH_EAST`. Entities do not occupy tiles, have no `Footprint`, and do not block objects or other entities. `World.addEntity` does not validate bounds.

## Register visuals

```kotlin
registrations {
    entities {
        register<Wolf>("wolf.png") {
            scale = 1f
            offsetY = 0f
        }
    }
}
```

Registration maps the game entity's exact Kotlin class to a visual. It does not spawn an instance. Entity sprite settings are `offsetX`, `offsetY`, optional world-unit `width`/`height`, `scale`, `renderPriority`, and optional `representativeDirection`. Entity sprites are anchored bottom-center at their continuous position. Lower render priorities draw before higher groups; the default is `0`.

Entities support static/animated sources, directional visuals, and state → direction visuals. See [Visuals and Animation](Visuals-and-Animation.md).

## Runtime operations

```kotlin
runtimeWolf.face(EntityDirection.NORTH_WEST)
runtimeWolf.teleport(EntityPosition(10.5f, 9.5f))

val removed = world.removeEntity(runtimeWolf)
```

`face` changes direction immediately; active movement may change it again on the next update. `teleport` changes position and cancels the current route. It accepts any position, while `world.teleportEntity(entity, position)` additionally checks that the target lies inside the world and returns `false` otherwise. `removeEntity` returns `false` when the wrapper is not in that world.

Properties of the game entity can be changed at any time through `runtimeWolf.entity`. A stateful visual reads them in the next frame.

`getEntities()` is a read-only live view, and `entityVersion` changes when entities are added or removed. Position/movement changes do not increment `entityVersion`.

Strata updates movement with simulation time before `StrataGame.updateGame(simulationDelta)`. A game controller can therefore observe completed routes in its update and choose the next action. Pass `simulationDelta` to such controllers so pause and time scaling apply consistently. See [Building a Game](Building-a-Game.md#worker-movement) for a complete controller.

An optional `factory` in the registration makes the type available in `strata.entities.spawnableEntries` and to the Spawn tool of the developer tools. Entities created with that tool are reported to `debug { tools { onEntitySpawned { ... } } }`, where a game can hand them to its controllers. While a developer tool holds an entity, `strata.debug.isEntityHeld(entity)` is `true`, and controllers should leave it alone.

## Identity and ownership

```mermaid
flowchart LR
    E[Wolf<br/>game data] -->|world.addEntity| W[WorldEntity<br/>position, direction, route]
    W -->|visual resolver sees both| R[Registered entity visual]
    A[Game AI] -->|findPath / followPath| W
```

Keep the returned `WorldEntity` when a controller needs to command or inspect that specific runtime instance. Do not try to cast it to the game entity; use `runtimeWolf.entity as Wolf` when the typed data is needed.

See [Movement and Pathfinding](Movement-and-Pathfinding.md), [Visuals and Animation](Visuals-and-Animation.md), and [Input and Picking](Input-and-Picking.md).
