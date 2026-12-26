# Building a game

This guide extends the first world from [Getting Started](Getting-Started.md) to a small game. The player constructs huts and workshops for gold, a worker walks to idle workshops, and working workshops earn gold.

The example is deliberately small, but it shows where each kind of game code belongs and uses only public API. It covers:

| File | Shows |
| --- | --- |
| [`Content.kt`](#content) | Terrain, objects, entities, and states of different sizes |
| [`BuildRules.kt`](#construction-rules) | Custom placement rules and rejection messages |
| [`BuildTool.kt`](#construction-tool) | A construction tool owned by the game |
| [`Selection.kt`](#selecting-objects) | Selecting, inspecting, highlighting, and removing objects |
| [`Production.kt`](#simulation) | Simulation, runtime visual states, and events |
| [`WorkerJobs.kt`](#worker-movement) | Custom traversal rules and movement along a path |
| [`Hud.kt`](#hud-and-status-indicators) | A HUD and world-anchored indicators |
| [`OutpostGame.kt`](#putting-it-together) | Configuration, input, and update order |

All files belong to the package `example.outpost` and need the build script from Getting Started. The game uses these images in `src/main/resources`, for 64×64 terrain tiles:

| File | Pixels | Content |
| --- | --- | --- |
| `tiles/grass.png`, `tiles/water.png` | 64×64 | Terrain with a 64×32 top face |
| `objects/hut.png` | 64×64 | 1×1 building |
| `objects/workshop-idle.png` | 128×96 | 2×2 building |
| `objects/workshop-working.png` | 160×144 | The same building with smoke and a wider roof |
| `entities/worker.png` | 32×48 | A person, standing at the bottom center |

## Content

The game defines its content types. Strata only knows the interfaces they implement.

```kotlin
package example.outpost

import com.mefabc24.strata.render.sprite.VisualStateId
import com.mefabc24.strata.scene.StrataScene
import com.mefabc24.strata.terrain.TerrainId
import com.mefabc24.strata.world.Entity
import com.mefabc24.strata.world.Footprint
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.Tile

enum class Ground : TerrainId { GRASS, WATER }

data class GroundTile(val ground: Ground) : Tile

class Hut : Placeable {
    override val footprint = Footprint.square(1)
}

enum class WorkshopState : VisualStateId { IDLE, WORKING }

class Workshop : Placeable {
    override val footprint = Footprint.square(2)

    /** Remaining working time in simulation seconds. */
    var workRemaining = 0f

    val state: WorkshopState
        get() = if (workRemaining > 0f) WorkshopState.WORKING else WorkshopState.IDLE
}

class Worker : Entity

fun StrataScene.registerContent() = registrations {
    terrain {
        register(Ground.GRASS, "grass.png")
        register(Ground.WATER, "water.png")
    }
    objects {
        register<Hut>("hut.png", factory = ::Hut)
        registerStateful<Workshop>(
            factory = ::Workshop,
            stateFor = { _, workshop -> workshop.state },
            selection = { sprite("workshop-idle.png") }
        ) {
            state(WorkshopState.IDLE) { sprite("workshop-idle.png") }
            state(WorkshopState.WORKING, settings = { width = 160f }) {
                sprite("workshop-working.png")
            }
        }
    }
    entities {
        register<Worker>("worker.png")
    }
}
```

Without a configured width, an object sprite is as wide as its projected footprint: 128 world units for a 2×2 object on 64-unit tiles. `WORKING` has wider art and therefore sets its own width. Its height follows from the aspect ratio, and both states stand on the same ground anchor. The footprint stays 2×2 in both states. See [size and offset per state](Visuals-and-Animation.md#size-and-offset-per-state).

## Construction rules

Strata checks world bounds and occupancy. Everything else is a rule of the game. A rule returns `null` to allow a position, or a `PlacementRejection` with an identifier that the game can translate:

```kotlin
package example.outpost

import com.mefabc24.strata.placement.PlacementDiagnostic
import com.mefabc24.strata.placement.PlacementFailureReason
import com.mefabc24.strata.placement.PlacementRejection
import com.mefabc24.strata.placement.PlacementRejectionId
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World

class Economy(gold: Int) {
    var gold = gold
        private set

    fun earn(amount: Int) {
        gold += amount
    }

    fun spend(amount: Int) {
        check(amount <= gold) { "Not enough gold." }
        gold -= amount
    }

    fun costOf(placeable: Placeable): Int = when (placeable) {
        is Hut -> 20
        is Workshop -> 50
        else -> 0
    }
}

enum class BuildRule : PlacementRejectionId { ON_WATER, TOO_EXPENSIVE }

class BuildRules(
    private val world: World,
    private val economy: Economy
) {
    fun rejectionFor(placeable: Placeable, position: TilePosition): PlacementRejection? {
        val tiles = PlacedObject(placeable, position.x, position.y).occupiedTiles()
        if (tiles.any { world.isWater(it) }) {
            return PlacementRejection(BuildRule.ON_WATER)
        }

        val missing = economy.costOf(placeable) - economy.gold
        return if (missing > 0) {
            PlacementRejection(BuildRule.TOO_EXPENSIVE, detail = "$missing")
        } else {
            null
        }
    }
}

fun World.isWater(position: TilePosition): Boolean =
    (getTile(position) as? GroundTile)?.ground == Ground.WATER

/** Player-facing text for a refused placement, or null for a valid one. */
fun PlacementDiagnostic.message(): String? = when (reason) {
    null -> null
    PlacementFailureReason.FOOTPRINT_OUTSIDE_WORLD -> "Outside the map"
    PlacementFailureReason.OCCUPIED_TILE,
    PlacementFailureReason.RESERVED_TILE_CONFLICT -> "Something is in the way"
    PlacementFailureReason.EXTERNAL_VALIDATOR_REJECTED -> when (rejectionId) {
        BuildRule.ON_WATER -> "Cannot build on water"
        BuildRule.TOO_EXPENSIVE -> "$detail gold missing"
        else -> "Cannot build here"
    }
}
```

`PlacedObject(...)` only calculates the covered tiles here. It does not place anything.

Rules run on every frame while a preview is visible, so they must be cheap and free of side effects. Gold is spent only after a successful placement.

## Construction tool

The tool connects a selected building type with the `PlacementController` of the scene. The controller draws the preview; the tool decides what happens after placing.

```kotlin
package example.outpost

import com.mefabc24.strata.event.EventBus
import com.mefabc24.strata.placement.PlacementController
import com.mefabc24.strata.world.Placeable
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.TilePosition

data class BuildingPlaced(val placed: PlacedObject)

class BuildTool(
    private val placement: PlacementController,
    private val economy: Economy,
    private val events: EventBus
) {
    val active: Boolean
        get() = placement.selectedFactory != null

    /** Explains the hovered position, or null while nothing is wrong. */
    val hint: String?
        get() = placement.currentDiagnostic?.message()

    fun select(factory: () -> Placeable) {
        placement.selectedFactory = factory
    }

    fun cancel() {
        placement.selectedFactory = null
    }

    fun placeAt(position: TilePosition): Boolean {
        val placed = placement.placeAt(position)
        if (placed != null) {
            economy.spend(economy.costOf(placed.placeable))
            events.publish(BuildingPlaced(placed))
        }
        // The click belongs to the tool even if the position was refused.
        return true
    }
}
```

`currentDiagnostic` describes the hovered tile. After a refused `placeAt`, `placement.lastPlacementDiagnostics` holds the reason. See [Placement](Placement.md) for dragged rectangles and paths, and for [limiting the cost](Placement.md#limit-the-cost-of-a-batch) of several objects at once.

## Selecting objects

```kotlin
package example.outpost

import com.badlogic.gdx.graphics.Color
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.World

class Selection(private val world: World) {
    var selected: PlacedObject? = null
        private set

    val description: String?
        get() = selected?.let { placed ->
            when (val building = placed.placeable) {
                is Workshop -> "Workshop: ${building.state.name.lowercase()}"
                else -> building::class.simpleName
            }
        }

    fun select(placed: PlacedObject?) {
        selected?.tint = null
        selected = placed
        placed?.tint = HIGHLIGHT
    }

    fun removeSelected() {
        val placed = selected ?: return
        select(null)
        world.remove(placed)
    }

    private companion object {
        val HIGHLIGHT = Color(1f, 0.85f, 0.4f, 1f)
    }
}
```

`placed.placeable` is the game object that the factory created, so its own state is directly available.

## Simulation

Game progress uses the delta passed to `updateGame`. It is zero while the simulation is paused and already includes the game speed.

```kotlin
package example.outpost

import com.mefabc24.strata.event.EventBus
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.World

data class WorkFinished(val workshop: PlacedObject)

class Production(
    private val world: World,
    private val economy: Economy,
    private val events: EventBus
) {
    fun start(placed: PlacedObject) {
        (placed.placeable as? Workshop)?.workRemaining = WORK_SECONDS
    }

    fun update(simulationDelta: Float) {
        for (placed in world.getObjects()) {
            val workshop = placed.placeable as? Workshop ?: continue
            if (workshop.workRemaining <= 0f) continue

            workshop.workRemaining -= simulationDelta
            if (workshop.workRemaining <= 0f) {
                economy.earn(REWARD)
                events.publish(WorkFinished(placed))
            }
        }
    }

    private companion object {
        const val WORK_SECONDS = 5f
        const val REWARD = 15
    }
}
```

Changing `workRemaining` is enough to change the sprite. Strata asks `stateFor` for the state in every frame.

`getObjects()` is a live view. A listener of `WorkFinished` must not place or remove objects while this loop runs; iterate over `getObjects().toList()` if that can happen.

## Worker movement

Strata finds paths and moves entities along them. The game decides who walks where, and which tiles can be entered:

```kotlin
package example.outpost

import com.mefabc24.strata.pathfinding.PathMovementMode
import com.mefabc24.strata.pathfinding.findPath
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import com.mefabc24.strata.world.WorldEntity
import com.mefabc24.strata.world.isOccupied
import com.mefabc24.strata.world.neighbors

class WorkerJobs(
    private val world: World,
    private val worker: WorldEntity,
    private val production: Production
) {
    private var target: PlacedObject? = null
    private var retryDelay = 0f

    fun update(simulationDelta: Float) {
        if (worker.isMoving) return

        target?.let { reached ->
            target = null
            if (reached in world.getObjects()) production.start(reached)
            return
        }

        // Searching again in every frame would be expensive if nothing is reachable.
        retryDelay -= simulationDelta
        if (retryDelay > 0f) return
        retryDelay = RETRY_SECONDS

        for (placed in world.getObjects()) {
            val workshop = placed.placeable as? Workshop ?: continue
            if (workshop.state == WorkshopState.IDLE && walkTo(placed)) {
                target = placed
                return
            }
        }
    }

    /** Walks to a free tile beside the footprint of [placed]. */
    private fun walkTo(placed: PlacedObject): Boolean {
        val start = worker.currentTile
        val path = placed.occupiedTiles()
            .flatMap { world.neighbors(it) }
            .distinct()
            .filter { canEnter(it) }
            .firstNotNullOfOrNull { entrance ->
                world.findPath(
                    start = start,
                    goal = entrance,
                    movementMode = PathMovementMode.EIGHT_WAY,
                    // The worker can always leave its tile, even if it was built over.
                    canEnter = { it == start || canEnter(it) }
                )
            } ?: return false

        worker.followPath(path, speed = 2.5f)
        return true
    }

    private fun canEnter(position: TilePosition): Boolean =
        !world.isWater(position) && !world.isOccupied(position)

    private companion object {
        const val RETRY_SECONDS = 1f
    }
}
```

`findPath` applies no rules of its own, and a route is not checked again after `followPath`. A game that needs to react to new obstacles searches again when `world.objectVersion` changes. See [Movement and Pathfinding](Movement-and-Pathfinding.md).

## HUD and status indicators

Panels and buttons use the engine-owned default skin. The indicator is a Scene2D label that follows a workshop in the world:

```kotlin
package example.outpost

import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.utils.Align
import com.mefabc24.strata.iso.IsoWorldView
import com.mefabc24.strata.ui.StrataUi
import com.mefabc24.strata.world.PlacedObject

class Hud(
    private val economy: Economy,
    private val buildTool: BuildTool,
    private val selection: Selection
) {
    private lateinit var goldLabel: Label
    private lateinit var messageLabel: Label
    private lateinit var indicator: StatusIndicator

    fun build(ui: StrataUi) {
        ui.panel {
            goldLabel = label("")
            row {
                button("Hut") { buildTool.select(::Hut) }
                button("Workshop") { buildTool.select(::Workshop) }
                button("Remove") { selection.removeSelected() }
            }
            messageLabel = label("")
        }
        indicator = StatusIndicator(ui)
    }

    fun update(view: IsoWorldView) {
        goldLabel.setText("Gold: ${economy.gold}")
        messageLabel.setText(buildTool.hint ?: selection.description ?: "")

        val placed = selection.selected
        val workshop = placed?.placeable as? Workshop
        if (placed != null && workshop != null && workshop.workRemaining > 0f) {
            indicator.show(view, placed, "${workshop.workRemaining.toInt() + 1}s")
        } else {
            indicator.hide()
        }
    }
}

/** A label above the sprite of an object in the world. */
class StatusIndicator(ui: StrataUi) {
    private val label = Label("", ui.skin).apply {
        touchable = Touchable.disabled
        isVisible = false
    }
    private val bounds = Rectangle()
    private val anchor = Vector2()

    init {
        // Added to the stage, because a layout would control the position.
        ui.stage.addActor(label)
    }

    fun show(view: IsoWorldView, placed: PlacedObject, text: String) {
        if (view.objectSpriteBounds(placed, bounds) == null) return hide()

        anchor.set(bounds.x + bounds.width / 2f, bounds.y + bounds.height)
        view.worldToScreen(anchor, anchor)
        label.stage.screenToStageCoordinates(anchor)

        label.setText(text)
        label.pack()
        label.setPosition(anchor.x, anchor.y, Align.bottom)
        label.isVisible = true
    }

    fun hide() {
        label.isVisible = false
    }
}
```

The indicator is projected again in every frame because the camera can move. Both vectors are reused, so this allocates nothing.

## Putting it together

```kotlin
package example.outpost

import com.badlogic.gdx.Input
import com.mefabc24.strata.Strata
import com.mefabc24.strata.StrataGame
import com.mefabc24.strata.desktop.DesktopLauncher
import com.mefabc24.strata.input.WorldInputBinding
import com.mefabc24.strata.input.WorldInputTrigger.KeyDown
import com.mefabc24.strata.input.WorldInputTrigger.MouseDown
import com.mefabc24.strata.iso.ObjectPickingMode
import com.mefabc24.strata.screen.ScreenId
import com.mefabc24.strata.world.EntityPosition
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import com.mefabc24.strata.world.WorldId

class OutpostGame : StrataGame() {
    private val world = World(width = 24, height = 24) { x, y ->
        GroundTile(if (x in 10..11 && y in 4..18) Ground.WATER else Ground.GRASS)
    }
    private val economy = Economy(gold = 150)
    private val rules = BuildRules(world, economy)
    private val selection = Selection(world)

    // These need the created scene. Bindings read them later, when input arrives.
    private lateinit var buildTool: BuildTool
    private lateinit var production: Production
    private lateinit var workerJobs: WorkerJobs
    private lateinit var hud: Hud

    override val strata = Strata().configure {
        scene(
            terrainDirectory = "tiles",
            objectDirectory = "objects",
            entityDirectory = "entities"
        ) {
            registerContent()
            placement {
                rejectionFor { placeable, position -> rules.rejectionFor(placeable, position) }
            }
            controls {
                gameplay { bindings = inputBindings() }
            }
        }
    }

    override fun onReady() {
        strata.worlds.register(WORLD, world) { tile -> (tile as GroundTile).ground }
        strata.worlds.activate(WORLD)

        buildTool = BuildTool(strata.placement, economy, strata.events)
        production = Production(world, economy, strata.events)
        workerJobs = WorkerJobs(
            world = world,
            worker = world.addEntity(Worker(), EntityPosition.centerOf(TilePosition(14, 14))),
            production = production
        )
        hud = Hud(economy, buildTool, selection)

        strata.screens.register(GAMEPLAY) {
            world(WORLD)
            ui { hud.build(this) }
        }
        strata.screens.navigate(GAMEPLAY)
    }

    override fun updateRealTime(realDelta: Float) {
        hud.update(strata.view)
    }

    override fun updateGame(simulationDelta: Float) {
        workerJobs.update(simulationDelta)
        production.update(simulationDelta)
    }

    private fun inputBindings(): List<WorldInputBinding> = listOf(
        WorldInputBinding.Tile(MouseDown(Input.Buttons.LEFT), { buildTool.active }) { x, y ->
            buildTool.placeAt(TilePosition(x, y))
        },
        WorldInputBinding.Object(
            MouseDown(Input.Buttons.LEFT),
            ObjectPickingMode.SPRITE_OR_FOOTPRINT,
            { !buildTool.active }
        ) { placed ->
            selection.select(placed)
            true
        },
        // Reached only if no object was hit.
        WorldInputBinding.NoPicking(MouseDown(Input.Buttons.LEFT), { !buildTool.active }) {
            selection.select(null)
            true
        },
        WorldInputBinding.NoPicking(MouseDown(Input.Buttons.RIGHT)) {
            buildTool.cancel()
            true
        },
        WorldInputBinding.NoPicking(KeyDown(Input.Keys.SPACE)) {
            strata.simulation.togglePause()
            true
        }
    )

    private companion object {
        val WORLD = WorldId("outpost")
        val GAMEPLAY = ScreenId("gameplay")
    }
}

fun main() {
    DesktopLauncher.launch(OutpostGame()) { title = "Outpost" }
}
```

Set `mainClass` to `example.outpost.OutpostGameKt` to start it.

Some details matter in larger games as well:

- **Setup and runtime are separate.** The scene block runs once, before any world exists. It may reference `rules`, but `strata.placement` and everything created in `onReady()` are available only inside lambdas that run later.
- **`inputBindings()` declares its return type.** It uses `strata`, and `strata` is initialized with it. Without the explicit type, the compiler reports a recursive problem.
- **The world is activated before `strata.placement` is read.** The controller belongs to the active world. With several worlds, read `strata.placement` when it is needed instead of storing it.
- **The screen is navigated to last.** Its UI is built on the first activation and needs `hud`.
- **UI wins over the world.** The panel blocks clicks and hides the placement preview behind it. No binding has to check for this.
- **Pausing stops `updateGame` time only.** The HUD, camera, and construction keep working.

## Next steps

- Test `BuildRules`, `BuildTool`, `Production`, and `WorkerJobs` without a window: [Testing](Testing.md)
- React to `BuildingPlaced` and `WorkFinished`, for example with sounds: [Events and Simulation](Events-and-Simulation.md) and [Audio](Audio.md)
- Offer game speeds or a fixed simulation step: [Events and Simulation](Events-and-Simulation.md)
- Add a menu and a pause overlay: [Screens and Worlds](Screens-and-Worlds.md)
- Pack the images into an atlas: [texture-atlas tools](../engine/tools/README.md)
