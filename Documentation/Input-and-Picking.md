# Input and picking

World input is configured as an ordered list of bindings. Each binding combines a trigger, an optional runtime predicate, a picking strategy, and a Boolean action. Returning `true` consumes the event and stops later bindings and camera processing for that event.

```mermaid
flowchart LR
    E[libGDX event] --> D[Developer UI]
    D -->|not consumed| S[Screen UI<br/>top to bottom]
    S -->|not consumed| P[Processors added<br/>by the game]
    P -->|not consumed| T[Active developer tool]
    T -->|not consumed| B[World bindings in order]
    B -->|not consumed| C[Camera input]
```

The first receiver that consumes an event ends its way. A screen overlay with `blocksInput = true` consumes everything that reaches it, including keys. The developer parts exist only if they are enabled in `debug {}`. While a tool of the Tool Rail is selected, it can consume clicks before the bindings of the game see them.

Strata installs its own `Gdx.input.inputProcessor`. Do not replace it; the engine would no longer receive any input.

## Pointer over UI

While the pointer is over UI that blocks input, the world behind it is not hovered: `hoveredTile` and `hoveredGridPosition` are `null`, and the hover preview is hidden. This applies to the game UI, to blocking screens, and to the Debug UI. Labels, empty layout space, and panels with `blocksInput = false` do not block.

An element blocks if it or one of its parents reacts to presses: buttons, other controls, and panels with `blocksInput = true`. A blocking screen overlay covers the whole window.

`hoveredGridPosition` being `null` tells a game that the pointer is over UI or that the window is minimized. There is no separate function for asking whether the pointer is over UI.

A press belongs to where it started. A drag that began in the world continues to receive drag and release events above UI, and a drag that began on UI does not hover the world. Key bindings of the kinds `Tile`, `Grid`, `Object`, and `Entity` are skipped while the pointer is over blocking UI, because they would act on a hidden target. `NoPicking` and `Pointer` key bindings run wherever the pointer is. They are not reached if a blocking overlay is visible or if a focused UI control, such as a text field, consumes the key.

Placement previews follow the hover state: the hover preview disappears over blocking UI, while the explicit preview of a running drag stays. See [Placement](Placement.md#hover-previews).

## Triggers

Current `WorldInputTrigger` variants are:

```kotlin
WorldInputTrigger.MouseDown(Input.Buttons.LEFT)
WorldInputTrigger.MouseDrag(Input.Buttons.LEFT)
WorldInputTrigger.MouseUp(Input.Buttons.LEFT)
WorldInputTrigger.KeyDown(Input.Keys.P)
```

The world processor remembers pressed buttons per pointer so drag and release triggers retain the original button. A binding's `enabled: () -> Boolean` predicate is evaluated when a matching event occurs.

`ControlsSettings` is snapshotted during scene creation:

```kotlin
controls {
    gameplay {
        bindings = gameInputBindings()
    }
}
```

The scene block runs before `onReady()`, so controllers created there do not exist yet. Refer to them only inside the `enabled` and action lambdas, which run when an event arrives:

```kotlin
private lateinit var painter: TerrainPainter // Created in onReady().

private fun gameInputBindings(): List<WorldInputBinding> = listOf(
    WorldInputBinding.Tile(
        trigger = WorldInputTrigger.MouseDown(Input.Buttons.LEFT),
        enabled = { painter.active }
    ) { x, y -> painter.begin(TilePosition(x, y)) }
)
```

Passing `painter.active` itself, or a function reference such as `painter::begin`, would read the controller during setup and fail.

Declare the return type of such a function. Because `strata` is initialized with the bindings, the compiler cannot infer the type once an action uses `strata`.

The bindings are fixed after setup and shared by all worlds. Use `enabled` to switch between tools, and `strata.world` and `strata.view` to address the active world. Bindings receive events only while a world is active; shortcuts for a UI-only screen belong in its UI or in a [custom processor](#custom-input-processors).

## Binding kinds

### Tile

`Tile` calls the action only when the pointer resolves to an actual ground tile inside the finite world:

```kotlin
WorldInputBinding.Tile(
    trigger = WorldInputTrigger.MouseDown(Input.Buttons.LEFT),
    enabled = { toolMode == ToolMode.PAINT }
) { x, y ->
    paint(TilePosition(x, y))
}
```

### Grid

`Grid` always supplies a logical grid coordinate, including positions outside the active world:

```kotlin
WorldInputBinding.Grid(
    trigger = WorldInputTrigger.MouseDrag(Input.Buttons.LEFT),
    enabled = { drag.active }
) { x, y ->
    drag.update(TilePosition(x, y))
}
```

### Drag gestures

Start with `Tile` when a gesture must begin inside the world. Use `Grid` for drag and release, so the gesture can update or finish after the cursor crosses the boundary or reaches the UI:

```kotlin
val left = Input.Buttons.LEFT
listOf(
    WorldInputBinding.Tile(WorldInputTrigger.MouseDown(left), { tool.active }) { x, y ->
        tool.begin(TilePosition(x, y))
    },
    WorldInputBinding.Grid(WorldInputTrigger.MouseDrag(left), { tool.active }) { x, y ->
        tool.dragTo(TilePosition(x, y))
    },
    WorldInputBinding.Grid(WorldInputTrigger.MouseUp(left), { tool.active }) { x, y ->
        tool.finish(TilePosition(x, y))
    }
)
```

`tool` can be the `DragBuildTool` from [Placement](Placement.md#explicit-and-drag-previews). Its functions return `false` while no drag is active, so other bindings can handle the event. Drag events arrive for every movement of the pointer, also within one tile.

### Object

```kotlin
WorldInputBinding.Object(
    trigger = WorldInputTrigger.MouseDown(Input.Buttons.RIGHT),
    mode = ObjectPickingMode.SPRITE_OR_FOOTPRINT
) { placed ->
    world.remove(placed)
    true
}
```

Object modes are:

| Mode | Behavior |
| --- | --- |
| `FOOTPRINT` | Pick the object occupying the finite tile under the pointer |
| `SPRITE_ALPHA` | Pick the frontmost visible object whose current sprite pixel is solid |
| `SPRITE_OR_FOOTPRINT` | Try sprite alpha, then footprint |
| `NONE` | Always produce no object |

### Entity

```kotlin
WorldInputBinding.Entity(
    trigger = WorldInputTrigger.MouseDown(Input.Buttons.LEFT),
    mode = EntityPickingMode.SPRITE_ALPHA
) { worldEntity ->
    select(worldEntity)
    true
}
```

Entity modes are `SPRITE_ALPHA` and `NONE`. Entities have no footprint-picking mode because they do not occupy tiles.

### NoPicking

`NoPicking` invokes an action without resolving a target. It is useful for keyboard shortcuts and cleanup that must run even when a mouse release is outside the world:

```kotlin
WorldInputBinding.NoPicking(
    trigger = WorldInputTrigger.MouseUp(Input.Buttons.LEFT),
    enabled = { painter.active }
) {
    painter.finish()
}
```

### Pointer

`Pointer` also skips picking, but passes the screen position. Use it for gestures in screen space, such as a selection rectangle, or for picking with own rules:

```kotlin
WorldInputBinding.Pointer(
    trigger = WorldInputTrigger.MouseDown(Input.Buttons.LEFT),
    enabled = { boxSelection.enabled }
) { screenX, screenY ->
    boxSelection.begin(screenX, screenY)
    true
}
```

The position has its origin at the top left, as in `Gdx.input`. `view.screenToWorld` and the `pick...` functions accept it directly.

## Consumption and ordering

Bindings with the same trigger are checked in list order. Disabled bindings and failed picks continue to the next binding. A picked action returning `false` also continues. Return `true` only when the game handled the event.

This lets a sprite-level entity selection run before a tile action on the same left click. If the entity action returns `false`, tile picking can still handle the event.

Set `strata.view.worldInputEnabled = false` to disable all world bindings. This clears tracked mouse-button state. Camera input is a separate processor; disable it through `strata.view.cameraController.enabled` or its control flags if needed.

## Custom input processors

Triggers cover mouse buttons, drags, and key presses. For everything else, such as key releases, mouse movement, or the wheel, add a libGDX `InputProcessor`:

```kotlin
private val shortcuts = object : InputAdapter() {
    override fun keyUp(keycode: Int): Boolean {
        if (keycode != Input.Keys.TAB) return false
        minimap.hide()
        return true
    }
}

override fun onReady() {
    strata.input.addUiProcessor(shortcuts)
}
```

Such processors run after the screen UI and before the world, in the order in which they were added. Return `true` only for handled events, because everything else would no longer reach the world and the camera. Remove a processor with `removeUiProcessor` when it is no longer needed.

A shortcut of the whole application, such as Alt+Enter for the full screen, has to come before the UI, which would otherwise also use the key. Register it with `strata.input.addShortcutProcessor` and remove it with `removeShortcutProcessor`. It sees every event first, so handle nothing but the shortcut itself.

A custom processor has limitations:

- It does not receive events that a screen UI consumed, or anything below a blocking overlay.
- It does not suppress hovering. Only Scene2D stages are recognized as UI at the pointer position. Any other processor counts as blocking only from a press it handled until its release.
- Handling `mouseMoved` does not influence `hoveredTile` or previews, because the view reads the pointer position itself. Camera movement with the keyboard also polls the keys, and is not affected by consumed key events.

The remaining public functions of `StrataInput` connect the engine's own layers and are not needed by games.

## Direct picking

The active view exposes:

```kotlin
val tile: TilePosition? = strata.view.pickTile(screenX, screenY)
val grid: TilePosition = strata.view.pickGrid(screenX, screenY)
val placed: PlacedObject? = strata.view.pickObject(
    screenX,
    screenY,
    ObjectPickingMode.SPRITE_ALPHA
)
val entity: WorldEntity? = strata.view.pickEntity(
    screenX,
    screenY,
    EntityPickingMode.SPRITE_ALPHA
)
```

`hoveredTile` and `hoveredGridPosition` hold the target under the pointer without another pick. See [World and Coordinates](World-and-Coordinates.md#convert-between-tiles-world-and-screen) for the opposite direction, from tiles, objects, and entities to the screen.

Object and entity picking are independent. `pickObject` returns the frontmost object even if an entity stands in front of it, and the other way round. When both react to the same button, put the entity binding first, so that an entity is never hidden behind a building that was clicked by accident. There is no function that returns the frontmost of both.

Sprite picking walks the current front-to-back render order, checks rendered bounds, and uses the alpha mask for the active state, direction, and animation frame. Alpha values of at least 16/255 count as solid. Missing visuals cannot be sprite-picked. Object `FOOTPRINT` remains available even if no visual is registered.

See [World and Coordinates](World-and-Coordinates.md), [Placement](Placement.md), and [Assets](Assets.md).
