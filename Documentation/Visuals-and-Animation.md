# Visuals and animation

Terrain, objects, and entities share one visual model. The internal preparation pipeline is:

```mermaid
flowchart LR
    S[Sprite source<br/>declared by public DSL] --> F[SpriteFrames<br/>static or looping]
    F --> V[Single or stateful visual definition]
    V --> R[Runtime state/direction resolution]
    R --> C[Current texture frame and alpha mask]
```

The concrete `SpriteSource` and prepared-definition types are internal. Game code declares them through `sprite`, `animated`, `spriteSheet`, `atlas`, and `animatedAtlas` builder calls. See [Assets](Assets.md) for path and sheet rules.

## Static and animated visuals

Convenience registrations cover common cases:

```kotlin
register<House>(sprite = "house.png")

registerAnimated<Campfire>(
    frames = listOf("fire-0.png", "fire-1.png", "fire-2.png"),
    frameDuration = 0.1f
)
```

A static visual has one frame. All animations loop. The scene owns one increasing animation clock; simple animations use it directly.

## Stateful visuals

`VisualStateId` is a marker for game-owned state identifiers:

```kotlin
enum class WorkshopState : VisualStateId {
    IDLE,
    WORKING
}
```

Register every possible result of `stateFor` during setup:

```kotlin
registerStateful<Workshop>(
    stateFor = { _, workshop -> workshop.state }
) {
    state(WorkshopState.IDLE) {
        sprite("workshop-idle.png")
    }
    state(WorkshopState.WORKING) {
        spriteSheet(
            path = "workshop-working.png",
            frameWidth = 64,
            frameHeight = 96,
            frameDuration = 0.1f
        )
    }
}
```

The resolver runs at runtime. Missing states fail instead of loading assets late. Strata compares state IDs but assigns no semantic meaning to `IDLE`, `WORKING`, or any other name.

### Size and offset per state

Sprites of different states rarely share the same dimensions. Pass `settings` to give a state its own offset, size, or scale:

```kotlin
registerStateful<Workshop>(
    stateFor = { _, workshop -> workshop.state },
    configure = { width = 64f }
) {
    state(WorkshopState.IDLE) { sprite("workshop-idle.png") }
    state(WorkshopState.WORKING, settings = { height = 140f; offsetY = -6f }) {
        sprite("workshop-working.png")
    }
}
```

`settings` starts with the values from `configure`, so a state changes only what it assigns: `WORKING` is still 64 units wide, and `offsetY += 4f` is relative to the registration. Assign `null` to `width` or `height` to return to automatic sizing. States without `settings` use the registration unchanged.

Values are resolved in this order:

| Setting | State with `settings` | Otherwise | Default |
| --- | --- | --- | --- |
| `offsetX`, `offsetY` | Assigned value | Registration | `0` |
| `width` | Assigned value | Registration | Object: projected footprint width. Entity: pixel width of the frame |
| `height` | Assigned value | Registration | From the width and the aspect ratio of the frame |
| `scale` | Assigned value | Registration | `1`; multiplies width and height |
| `renderPriority` | Not available | Registration | `0` |

Automatic height is calculated from the active frame, so states with differently tall images of the same width need no settings at all. A state needs its own `width` when its art is wider or narrower than that of the other states. This building grows in three stages on the same 2×2 footprint, on 64-unit tiles:

```kotlin
registerStateful<Tower>(
    stateFor = { _, tower -> tower.stage }
) {
    // 128x64 pixels: exactly as wide as the footprint.
    state(TowerStage.FOUNDATION) { sprite("tower-foundation.png") }
    // 128x192 pixels: same width, automatically taller.
    state(TowerStage.BUILT) { sprite("tower-built.png") }
    // 176x256 pixels: banners overhang the footprint by 24 units on each side.
    state(TowerStage.DECORATED, settings = { width = 176f }) {
        sprite("tower-decorated.png")
    }
}
```

Sprites stay centered over the footprint and aligned at its front corner, so no offsets are needed when the art follows the same alignment.

The active state's settings apply to drawing, culling, sprite bounds, sprite picking, and previews. The footprint, the position, and `renderPriority` belong to the object and never change with its state. A visual change therefore never blocks or frees tiles, and it does not reorder objects. Entity states accept the same `settings`, which apply to every direction of the state.

For objects, `settings` do not apply to the `selection` visual, which uses the registration values. Settings are fixed after setup. To vary single objects at runtime, change their state or [tint](Objects.md#tint).

### Change the state at runtime

There is no function to set a state. Change the game data that `stateFor` reads, and the next frame shows the new state:

```kotlin
(placed.placeable as Workshop).state = WorkshopState.WORKING
```

The switch is immediate, without blending. A transition animation is a separate state that the game shows for a limited time.

A preview uses its own instance created by the factory, so it shows the state of a new object.

## Playback clocks

`VisualPlayback.LOCAL` restarts a state's animation from frame zero when that runtime identity enters the state. `SYNCHRONIZED` uses the scene clock, keeping every user of that state on the same frame schedule. The scene clock advances with `strata.simulation`, so pausing freezes world visuals and changing `timeScale` changes their playback speed. Camera and UI timing remain unscaled.

Object and entity state builders default to `LOCAL`; terrain states default to `SYNCHRONIZED`. Override a state when needed:

```kotlin
state(
    id = WorkshopState.WORKING,
    playback = VisualPlayback.SYNCHRONIZED
) {
    spriteSheet("working.png", 64, 96, 0.1f)
}
```

State transitions are observed when the visual is resolved for rendering/picking. Local playback state is tracked by runtime identity. Objects use the underlying `Placeable` identity; entities use the `WorldEntity` identity. Place a separate `Placeable` instance for every object; several placements of one instance would share its state and playback.

## Directional entity visuals

Direction is engine-owned spatial state. Semantic state is game-owned. Resolution for a stateful directional entity is:

```mermaid
flowchart LR
    S[Game state<br/>WolfState.WALK] --> D[Engine direction<br/>SOUTH_EAST]
    D --> F[SpriteFrames<br/>current animation frame]
```

For direction alone, use `registerDirectional` and define either the four diagonal base directions or all eight directions:

```kotlin
registerDirectional<Guard> {
    direction(EntityDirection.NORTH_EAST) { sprite("guard-ne.png") }
    direction(EntityDirection.SOUTH_EAST) { sprite("guard-se.png") }
    direction(EntityDirection.SOUTH_WEST) { sprite("guard-sw.png") }
    direction(EntityDirection.NORTH_WEST) { sprite("guard-nw.png") }
}
```

Each direction may use any common static or animated source. A four-direction registration is valid for all runtime directions: `NORTH`, `EAST`, `SOUTH`, and `WEST` fall back clockwise to `NORTH_EAST`, `SOUTH_EAST`, `SOUTH_WEST`, and `NORTH_WEST`. Define all eight when the art has screen-cardinal facings.

## Stateful directional sprite sheets

This wolf derives its game state from engine movement and then selects a direction-specific row:

```kotlin
enum class WolfState : VisualStateId { IDLE, WALK }

registerStateful<Wolf>(
    stateFor = { entity ->
        if (entity.isMoving) WolfState.WALK else WolfState.IDLE
    },
    configure = {
        offsetY = -24f
    }
) {
    state(WolfState.IDLE) {
        directionalSpriteSheet(
            path = "wolf/wolf-idle.png",
            frameWidth = 64,
            frameHeight = 64,
            frameDuration = 0.2f,
            framesPerDirection = 4,
            directionRows = DIRECTION_ROWS
        )
    }

    state(WolfState.WALK) {
        directionalSpriteSheet(
            path = "wolf/wolf-run.png",
            frameWidth = 64,
            frameHeight = 64,
            frameDuration = 0.1f,
            framesPerDirection = 8,
            directionRows = DIRECTION_ROWS
        )
    }
}

val DIRECTION_ROWS = mapOf(
    EntityDirection.SOUTH_WEST to 0,
    EntityDirection.SOUTH_EAST to 1,
    EntityDirection.NORTH_WEST to 2,
    EntityDirection.NORTH_EAST to 3
)
```

`directionRows` must contain either the four diagonal base directions or all eight `EntityDirection` values, with distinct non-negative rows. Sheet dimensions must divide by frame dimensions. If `framesPerDirection` is supplied, it must equal the number of columns in each row; it does not truncate a longer row.

Within `EntityStatefulVisualBuilder.state`, a state may define one non-directional source, four or eight individual directions, or one directional sheet. These forms cannot be mixed in the same state.

`EntitySpriteSettings.representativeDirection` selects a stable facing for menus and Debug Spawn previews. A stateful registration can similarly call `representativeState(...)`; each defaults to the first suitable registered choice when omitted.

## Registry access caveat

`TerrainEntry.sprite`, `ObjectEntry.visual`, and `EntityEntry.visual` are single-visual conveniences. They reject stateful registrations; the entity convenience also rejects directional registrations. Runtime rendering uses the appropriate `resolve(...)` path. Game UI should use `ObjectEntry.selectionVisual` for constructible object choices.

See [Rendering](Rendering.md), [Objects](Objects.md), and [Entities](Entities.md).
