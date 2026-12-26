# Placement

Strata separates low-level world mutation from interactive placement:

- `World.place` validates a concrete `Placeable` and mutates the world.
- `PlacementController` manages a selected factory, hover or explicit previews, additional validation, and placement calls.
- `World.relocate` moves an existing object; see [Objects](Objects.md#move-an-object).
- `TilePathResolver` and `TilePathSelection` select logical tile chains independently of objects and worlds.
- Game code decides tool modes, drag policy, selection UI, sounds, and what to do after a successful placement.

## Enable placement for a scene

```kotlin
placement {
    preview {
        objects {
            enabled = true
            boundsPolicy = PlacementPreviewBoundsPolicy.ALL_TILES_INSIDE
            validColor = Color(0.35f, 0.75f, 0.3f, 0.7f)
            invalidColor = Color(1f, 0.25f, 0.25f, 0.7f)
        }
        entities {
            enabled = true
            validColor = Color(0.35f, 0.75f, 0.3f, 0.7f)
            invalidColor = Color(1f, 0.25f, 0.25f, 0.7f)
        }
    }
    validator { placeable, position ->
        gameRules.allowBuild(placeable, position)
    }
}
```

The block is optional. It snapshots `PlacementSettings`; a controller is created for each registered world. Object preview settings configure the placement controller and the Debug Move tool. Entity preview settings configure Debug Spawn and Move previews. Both preview types default to enabled with green valid and red invalid tints. The custom validator supplements geometric `World.canPlace` rules.

The rules apply to all registered worlds and do not receive the world as an argument. In a game with several worlds, use `strata.world` inside the rule. It is the displayed world, to which `strata.placement` and all interactive previews belong.

For a world that is not displayed, such as one that an AI player builds in, create a controller whose rules are bound to that world:

```kotlin
val placement = PlacementController(
    world = otherWorld,
    rejectionFor = BuildRules(otherWorld, economy)::rejectionFor
)
```

[Building a Game](Building-a-Game.md) contains a complete construction tool with rules, costs, and messages.

## Explain rejections

A validator only answers yes or no. Use `rejectionFor` to also tell why a placement is not allowed; `null` allows it:

```kotlin
enum class BuildRule : PlacementRejectionId { NO_ROAD, TOO_EXPENSIVE }

placement {
    rejectionFor { placeable, position ->
        when {
            !roads.isConnected(position) -> PlacementRejection(BuildRule.NO_ROAD)
            else -> budget.missingFor(placeable)?.let { missing ->
                PlacementRejection(BuildRule.TOO_EXPENSIVE, detail = "$missing")
            }
        }
    }
}
```

Every `PlacementDiagnostic` then carries the reason:

```kotlin
val diagnostic = strata.placement.currentDiagnostic
when {
    diagnostic == null || diagnostic.valid -> hideHint()
    diagnostic.rejectionId == BuildRule.NO_ROAD -> showHint("needs a road")
    diagnostic.reason == PlacementFailureReason.OCCUPIED_TILE -> showHint("occupied")
}
```

`reason` is `EXTERNAL_VALIDATOR_REJECTED` for all game rules and names the failed check for all engine rules. Strata neither interprets nor translates `rejectionId` and `detail`; only the Debug UI prints them.

`validator` and `rejectionFor` can be combined, and both must allow a placement. The first failing check determines the reason:

| | Check | `reason` | `rejectionId` and `detail` |
| --- | --- | --- | --- |
| 1 | Footprint inside the world | `FOOTPRINT_OUTSIDE_WORLD` | `null` |
| 2 | Tiles free of objects | `OCCUPIED_TILE` | `null` |
| 3 | No conflict with an earlier preview of the same gesture | `RESERVED_TILE_CONFLICT` | `null` |
| 4 | `validator` | `EXTERNAL_VALIDATOR_REJECTED` | `null` |
| 5 | `rejectionFor` | `EXTERNAL_VALIDATOR_REJECTED` | From the returned `PlacementRejection` |

Game rules therefore only see positions that are free and inside the world. Previews are validated every frame, so keep both cheap and do not change the game in them.

### Show a message to the player

Translate diagnostics in one place. Because `rejectionId` is an identifier of the game, a missing case is easy to notice:

```kotlin
fun messageFor(diagnostic: PlacementDiagnostic): String? = when (diagnostic.reason) {
    null -> null
    PlacementFailureReason.FOOTPRINT_OUTSIDE_WORLD -> "Outside the map"
    PlacementFailureReason.OCCUPIED_TILE,
    PlacementFailureReason.RESERVED_TILE_CONFLICT -> "Something is in the way"
    PlacementFailureReason.EXTERNAL_VALIDATOR_REJECTED -> when (diagnostic.rejectionId) {
        BuildRule.NO_ROAD -> "Needs a road"
        BuildRule.TOO_EXPENSIVE -> "${diagnostic.detail} gold missing"
        else -> "Cannot build here"
    }
}
```

Which diagnostic to read depends on the moment:

| Property | Describes | Reset |
| --- | --- | --- |
| `currentDiagnostic` | The hovered position, or the last position of an explicit preview | `null` without a valid hover target or selection |
| `previewDiagnostics` | Every shown preview, in the order of `previews` | Together with the previews |
| `lastPlacementDiagnostics` | Every distinct origin of the latest `placeAt` call or finished path | At the next such call |

`diagnose(placeable, position)` runs the same checks for any object and position without a preview, for example to find suitable positions for an AI player.

## Select and place

Set a factory after creation. A fresh object is required for every placement:

```kotlin
strata.placement.selectedFactory = ::House

val placed = strata.placement.placeAt(TilePosition(5, 5))
if (placed != null) {
    strata.audio.playSound(BuildingSound.PLACE)
}
```

`lastPlacementDiagnostics` explains the most recent `placeAt` call or finished path, with one result per distinct origin. Read it when a placement was refused instead of validating again.

Assigning `selectedFactory` immediately creates a separate preview-only instance and clears current previews. `selectedPlaceable` exposes that preview instance; it is never added to the world. Setting the factory to `null` clears selection and previews.

`enabled = false` prevents placement and clears previews while retaining the factory. Re-enabling restores hover previews on a subsequent scene update.

## Hover previews

The scene calls `PlacementController.update(view.hoveredTile)` every frame. With an enabled controller and selected factory, it creates one preview for the hovered logical tile when the configured bounds policy allows it. `PlacementPreview.valid` combines world occupancy/bounds with the game validator.

`hoveredTile` is `null` while the pointer is over blocking UI, so hover previews disappear there and return with the pointer. Games do not have to disable placement themselves. Explicit previews belong to a gesture and stay until the game changes them.

`PlacementPreviewBoundsPolicy` affects visibility only; final placement still requires every footprint tile to be inside the world:

| Policy | Preview visibility |
| --- | --- |
| `ALL_TILES_INSIDE` | Every footprint tile must be in-world; this is the default |
| `ORIGIN_INSIDE` | The placement origin must be in-world |
| `ANY_TILE_INSIDE` | At least one footprint tile must be in-world |
| `ALWAYS` | The preview may be fully outside the world |

Disabling object previews suppresses drawing but does not disable validation or placement.

## Explicit and drag previews

```kotlin
placement.previewAt(
    listOf(
        TilePosition(2, 2),
        TilePosition(3, 2),
        TilePosition(4, 2)
    )
)
```

`previewAt` enters explicit-preview mode, suppressing hover updates until `clearPreviewPositions()`. Duplicate origins after the first are ignored. Valid earlier previews reserve their occupied tiles in the preview calculation, so later conflicting previews are marked invalid without mutating the world. `previewDiagnostics` is aligned with the previews that are actually shown; `currentDiagnostic` reports the most recently evaluated origin. `diagnose(...)` exposes the same authoritative checks for game UI.

```kotlin
val placed: List<PlacedObject> = placement.placeAt(origins)
placement.clearPreviewPositions()
```

Batch placement also ignores duplicate origins, proceeds in order, and is non-transactional: successful earlier placements remain if later positions fail. It calls the factory once per origin.

### Limit the cost of a batch

The rules run for each origin separately, after the earlier objects of the batch were placed or reserved. A rule that only compares the price of one object with the available gold therefore accepts a batch that is too expensive as a whole. Strata has no notion of costs, but the order of the checks is guaranteed, so a game can count what it has accepted so far:

- `rejectionFor` is the last check. If it returns `null`, the origin is accepted.
- It is asked once for each distinct origin that passed the other checks, in order.
- All calls happen before `previewAt` or `placeAt` returns.

```kotlin
class BuildBudget(private val economy: Economy) {
    /** Costs accepted in the running batch, or null outside of a batch. */
    private var reserved: Int? = null

    /** Checks all positions of [action] against the same gold. */
    fun <T> forBatch(action: () -> T): T {
        reserved = 0
        return try {
            action()
        } finally {
            reserved = null
        }
    }

    /** Must be the last rule, because an accepted object is counted. */
    fun rejectionFor(placeable: Placeable): PlacementRejection? {
        val cost = economy.costOf(placeable)
        val alreadyReserved = reserved ?: 0
        val missing = alreadyReserved + cost - economy.gold
        if (missing > 0) {
            return PlacementRejection(BuildRule.TOO_EXPENSIVE, detail = "$missing")
        }
        if (reserved != null) reserved = alreadyReserved + cost
        return null
    }
}
```

Wrap the preview and the placement in the same way. Both then stop at the same origin, the preview shows the unaffordable rest as invalid, and the diagnostics report the reason:

```kotlin
budget.forBatch { placement.previewAt(origins) }

val placed = budget.forBatch { placement.placeAt(origins) }
economy.spend(placed.sumOf { economy.costOf(it.placeable) })
```

For paths, wrap `begin`, `update`, `addWaypoint`, and `finish()`. Pass a last endpoint to `update` in a batch of its own: `finish(end)` validates the preview and the placement in one call and would count twice.

### Drag a rectangle

A game-side drag controller chooses a rectangle, calculates footprint-aligned origins, calls `previewAt` during the drag, calls `placeAt` on release, and always leaves explicit mode:

```kotlin
class DragBuildTool(private val placement: PlacementController) {
    private var start: TilePosition? = null

    fun begin(position: TilePosition): Boolean {
        if (placement.selectedFactory == null) return false
        start = position
        placement.previewAt(listOf(position))
        return true
    }

    fun dragTo(position: TilePosition): Boolean {
        val from = start ?: return false
        placement.previewAt(origins(from, position))
        return true
    }

    fun finish(position: TilePosition): Boolean {
        val from = start ?: return false
        placement.placeAt(origins(from, position))
        cancel()
        return true
    }

    fun cancel() {
        start = null
        placement.clearPreviewPositions()
    }

    /** Origins from the start towards the end, one footprint apart. */
    private fun origins(from: TilePosition, to: TilePosition): List<TilePosition> {
        val offsets = placement.selectedPlaceable?.footprint?.offsets ?: return emptyList()
        val width = offsets.maxOf { it.x } - offsets.minOf { it.x } + 1
        val height = offsets.maxOf { it.y } - offsets.minOf { it.y } + 1
        return steps(from.y, to.y, height).flatMap { y ->
            steps(from.x, to.x, width).map { x -> TilePosition(x, y) }
        }
    }

    private fun steps(from: Int, to: Int, size: Int): IntProgression =
        if (to >= from) from..to step size else from downTo to step size
}
```

[Drag gestures](Input-and-Picking.md#drag-gestures) shows the matching bindings. The Build tool of the developer tools offers rectangles and paths as well, but it is meant for development and cannot be reused by a game.

## Direct tile paths

`DirectTilePathResolver.resolve(start, end)` selects an eight-connected grid line
with both endpoints included. It uses Bresenham rasterization with canonical
tie-breaking: reversing endpoints reverses the same chain. It does not route
around obstacles or clip to world bounds. Unlike `World.findPath`, this API
answers which tiles the user is drawing, independently of traversal rules.

```kotlin
val selection = TilePathSelection() // optionally supply a TilePathResolver
selection.start(TilePosition(2, 2))
selection.addWaypoint(TilePosition(6, 4))
selection.addWaypoint(TilePosition(8, 8))
selection.previewTo(TilePosition(10, 9))
val livePath: List<TilePosition> = selection.positions
val finishedPath: List<TilePosition> = selection.finish()
```

Confirmed segments are cached; cursor changes resolve only the segment from the
latest waypoint. Shared junctions occur once. Nonconsecutive revisits remain in
the logical chain; the placement pipeline deduplicates origins before creating
objects. Lists are read-only snapshots. `cancel()` and `clear()` discard all
selection state; `finish()` returns the combined path and also returns to idle.
`previewTo(null)` removes only the unfinished segment. There is no waypoint limit.
Custom resolvers must return ordered endpoints and an eight-connected chain
without consecutive duplicates. Alternative routing remains separate from selection.

## Path placement and previews

Each placement controller owns `path: PathPlacementController`. It reuses the
same explicit preview calculation and batch placement as rectangular dragging:

```kotlin
placement.selectedFactory = ::Marker // a game-owned Placeable
val path = placement.path
path.begin(TilePosition(2, 2))
path.addWaypoint(TilePosition(6, 4))
path.addWaypoint(TilePosition(8, 8))
path.update(cursorGridPosition)
val logicalPath = path.positions
val placed = path.finish() // uses the same cached logical path as the preview
```

`update` revalidates the complete preview, including confirmed segments, while
only resolving the unfinished segment. Bounds visibility, footprint reservations,
occupancy, colors, preview enablement, and external validation remain the normal
placement rules. Invalid origins are skipped in order, exactly as for batch
placement; there is no all-or-nothing policy. Large footprints can conflict with
neighboring origins and are validated rather than changing the selected path.

`finish(end)` can update the last endpoint before placement. `finish()`, `cancel()`,
and `clear()` clear path state and explicit previews. Changing the selected factory,
disabling placement, calling `clearPreviewPositions()`, starting explicit previews
or another placement operation, or deactivating the world cancels the active path.
Games should also cancel when leaving their path tool. Assign `path.resolver` to
use another resolver; this cancels any current selection.

Preview and placement share logical origins, but placement always rechecks the
current world and validator. Selected factories should produce consistent
footprints and validators should avoid side effects so previews can predict results.

## Input policy

Interactive placement normally combines a `Tile` mouse-down binding with `Grid` drag/up bindings. `Tile` ensures the gesture begins inside the world. `Grid` lets the game finish or update a drag even when the pointer leaves it. Tool controllers should cancel explicit previews when leaving build mode.

See [Objects](Objects.md) and [Input and Picking](Input-and-Picking.md).
