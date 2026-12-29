# UI

Strata's UI layer is a Kotlin construction API over libGDX Scene2D. It supplies lifecycle integration, common layouts and controls, theme mapping, selection helpers, and input priority. Screen UI uses engine-owned default resources, so ordinary game UI requires no libGDX imports. Scene2D remains available as an advanced escape hatch.

## Lifecycle and ownership

Define UI as part of a registered screen, normally in `onReady()`:

```kotlin
override fun onReady() {
    strata.screens.register("menu") {
        ui {
            panel {
                label("My Game")
                button("Play") { navigate("gameplay") }
            }
        }
    }
}
```

Each screen may own one UI. Strata creates and disposes its `Stage`, updates it while the screen is visible, draws visible screen UIs in stack order, and resizes its `ScreenViewport`. UI is created on first activation and retained across navigation.

The default screen UI skin and resource-path image textures are engine-owned. Advanced code may call `ui(customSkin, theme) { ... }`; the caller then owns that skin. The compatibility `strata.createUi(customSkin) { ... }` API remains available for a single persistent UI outside screen navigation.

## Root and layouts

Set `scale = 1.25f` in a screen's `ui` block for a larger stage UI. A smaller
logical area fits in the same window. [High-resolution UI](High-Resolution-UI.md)
shows how to change the scale at runtime, keep text sharp and read desktop scaling.

`StrataUi.root` is a top-left-aligned `StrataColumn` that fills the stage. It does not consume input in empty areas. Builders exist on both `StrataUi` and nested `StrataLayout` values:

```kotlin
column(padding = StrataInsets.all(12f)) {
    label("Selected object")
    row {
        button("Place") { placeSelected() }
        button("Cancel") { cancelTool() }
    }
    grid(columns = 3) {
        // Controls fill rows left-to-right.
    }
    expander("Advanced", expanded = false) {
        toggleButton("Show grid") { enabled ->
            strata.debug.visuals.grid.enabled = enabled
        }
    }
}
```

Use `StrataAlignment` to align layouts without libGDX constants. `image("ui/icon.png")` and the resource-path `imageButton` overload load classpath images whose textures are disposed with the UI. Raw Scene2D alignment integers, `Drawable` overloads, `actor`, `cell`, `skin`, and `stage` remain available for advanced customization.

Available containers are vertical `column`, horizontal `row`, fixed-column `grid`, overlaid `stack`, collapsible `expander`, and vertical `panel`. `actor(customActor)` adds any Scene2D actor.

Layouts are regular Scene2D `Table` actors. Call `.cell { ... }` immediately after adding an actor to configure its `Cell`. Helpers `hugX`, `hugY`, `hug`, `fillAvailableX`, `fillAvailableY`, `fillAvailable`, `fixedWidth`, `fixedHeight`, and `fixedSize` cover common sizing choices.

### Scrolling and reflowing content

`scrollColumn` is a column that scrolls vertically. It needs a limited height, usually from its cell. `responsiveGrid` arranges buttons of equal width and adapts the number of columns to the available width:

```kotlin
panel {
    scrollColumn {
        responsiveGrid(minimumItemWidth = 110f, maximumColumns = 3) {
            for (entry in strata.objects.constructibleEntries) {
                button(entry.type.simpleName.orEmpty()) { strata.placement.selectedFactory = entry::create }
            }
        }.cell { growX() }
    }.cell { width(360f).height(240f) }
}
```

`responsiveGrid` offers `button`, `selectableButton`, and `actor`. Its items share the fixed `itemHeight`.

## Panels and input

Panels use an optional `StrataPanelStyle` from the skin and block pointer down/scroll over their full bounds by default, including padding:

```kotlin
panel(
    styleName = "toolbar",
    padding = StrataInsets.symmetric(horizontal = 12f, vertical = 8f),
    blocksInput = true
) {
    label("World tools")
}
```

Set `blocksInput = false` for a decorative overlay. The UI stage is registered before world input, so consumed panel/control events do not click through to world bindings. Empty root space does not block the world. The world is not hovered behind blocking UI either; see [Input and Picking](Input-and-Picking.md#pointer-over-ui).

## Theme and skin styles

`StrataUiTheme` stores style names and default spacing; it owns no resources. It maps label, button, toggle button, image button, selectable image button, panel, and separator roles.

Text controls expect normal Scene2D `Label.LabelStyle` and `TextButton.TextButtonStyle`. Image controls expect `ImageButton.ImageButtonStyle`. Add Strata-specific styles with their explicit types:

```kotlin
skin.add(
    "toolbar",
    StrataPanelStyle(
        background = panelDrawable,
        padding = StrataInsets.all(12f)
    ),
    StrataPanelStyle::class.java
)

skin.add(
    "toolbar",
    StrataSeparatorStyle(separatorDrawable, thickness = 1f),
    StrataSeparatorStyle::class.java
)
```

Calling `separator()` requires `theme.separatorStyle`; otherwise pass a concrete style or style name. Panel and separator drawables remain skin-owned.

## Controls and selection

Builders provide labels, momentary text/image buttons, toggle buttons, separators, spacers, and value-bound selectable text/image buttons.

```kotlin
val terrainGroup = selectionGroup(
    options = TerrainType.entries,
    initialSelection = TerrainType.GRASS
) { selected ->
    painter.terrain = selected
}

row {
    for (terrain in TerrainType.entries) {
        selectableButton(
            text = terrain.name,
            value = terrain,
            group = terrainGroup
        )
    }
}
```

A required `selectionGroup` always selects one option, defaulting to the first when no initial value is supplied. `optionalSelectionGroup` may start and remain `null`; `clearSelection()` works only for optional groups. Options are fixed, non-null, and unique.

Game code may call `group.select(value)` directly. Callbacks fire only on subsequent changes, not at registration time. Builder-created selection controls and callbacks are detached when the UI is disposed. When constructing `StrataSelectableButton` or `StrataSelectableImageButton` directly, call `detach()` if its lifetime is shorter than the group.

### Values and choices

`numericStepper` and `dropdown` edit a single value. They call `onChanged` only when the value actually changes:

```kotlin
val speed = numericStepper(
    label = "Speed",
    value = 1f,
    minimum = 0.5f,
    maximum = 4f,
    step = 0.5f,
    decimals = 1
) { value -> strata.simulation.timeScale = value }

val terrain = dropdown(
    options = TerrainType.entries,
    selected = TerrainType.GRASS,
    displayText = { it.name.lowercase() }
) { selected -> painter.terrain = selected }
```

If the value can also change elsewhere, update the control with `speed.sync(value)`, `terrain.sync(value)`, or `syncChecked(checked)` on a toggle button. These functions do not call back. Assigning `value` does.

## Hover and popovers

`onHover` reports when the pointer enters or leaves any actor. `popover` creates a floating panel for explanations that is drawn above other UI and never receives input:

```kotlin
ui {
    val details = popover(width = 220f, height = 90f) {
        label("Workshop")
        label("Costs 50 gold")
    }
    panel {
        val toolbar = this
        button("Workshop") { buildTool.select(::Workshop) }.onHover(
            entered = { button -> details.showRightOf(toolbar, button) },
            exited = { details.hide() }
        )
    }
}
```

`showRightOf` places the popover beside the container, at the height of the anchor. If there is no room on the right, it moves to the left side, and it stays inside the window. It does not follow later movements of the anchor. `popover` is available on `StrataUi`, not inside nested layouts, and its size is fixed.

## Update UI from the game

There is no data binding. Keep references to the actors that change and set their values in `updateRealTime`, which also runs while the simulation is paused:

```kotlin
private lateinit var goldLabel: Label

override fun onReady() {
    strata.screens.register("gameplay") {
        world("main")
        ui { panel { goldLabel = label("") } }
    }
    strata.screens.navigate("gameplay")
}

override fun updateRealTime(realDelta: Float) {
    goldLabel.setText("Gold: ${economy.gold}")
}
```

The `ui` block runs when the screen is activated for the first time. In a game that starts with a menu, `goldLabel` does not exist until then. Either check `::goldLabel.isInitialized`, or keep the update function together with the UI and call it only while the screen is visible.

`label` returns a normal Scene2D `Label`. `isVisible = false` hides an actor but keeps its space in the layout.

## World-anchored UI

Health bars, names, and progress labels are ordinary Scene2D actors whose position is projected from the world in every frame. Three steps lead from the world to the stage:

1. Take an anchor from the view, for example `objectSpriteBounds` or `entityWorld`.
2. Convert it with `worldToScreen` to screen coordinates, which start at the top left.
3. Convert these with `stage.screenToStageCoordinates` to stage coordinates, which start at the bottom left.

```kotlin
private val bounds = Rectangle()
private val anchor = Vector2()

fun update(view: IsoWorldView, entity: WorldEntity, label: Label) {
    val sprite = view.entitySpriteBounds(entity, bounds)
    label.isVisible = sprite != null
    if (sprite == null) return

    anchor.set(sprite.x + sprite.width / 2f, sprite.y + sprite.height)
    view.worldToScreen(anchor, anchor)
    label.stage.screenToStageCoordinates(anchor)
    label.setPosition(anchor.x, anchor.y, Align.bottom)
}
```

- Add the actor with `ui.stage.addActor(label)`. An actor inside a `column` or `row` is positioned by the layout.
- Set `touchable = Touchable.disabled` unless the player should click on it. Otherwise it blocks the world behind it.
- Call the function in `updateRealTime`. The camera and the entities have already moved in this frame, so the label does not lag behind.
- Anchored UI keeps its size when the camera zooms. Scale the actor yourself if it should follow, using `view.camera.zoom`.
- Sprite bounds change with animation frames of different heights. Use `objectCenterWorld` or `entityWorld` with a fixed offset for a steady position.
- Remove the actor when its object disappears. Objects outside the view still return a position, outside the window.

[Building a Game](Building-a-Game.md#hud-and-status-indicators) contains a complete indicator with imports.

## Developer UI

The built-in Debug Window and Tool Rail use the same engine UI primitives, but their internal builders, layouts, and synchronization classes are not public game UI API. They are meant for development. Players should not need them, and a game does not have to include them in its own screens.

See [Input and Picking](Input-and-Picking.md) and [Debugging](Debugging.md).
