# Testing game logic

Much of a game built on Strata can run in ordinary unit tests, without a window or a graphics context. This guide shows which engine types can be used there.

## What works without a window

| Available in plain tests | Needs a running application |
| --- | --- |
| `World`, terrain, overlays, objects, entities, and queries | `IsoWorldView`, rendering, camera, and picking |
| `findPath` and diagnostic searches | `strata.worlds.register(...)`, which creates a view |
| `PlacementController`, its previews, and diagnostics | Registered visuals, assets, and audio playback |
| `TilePathSelection` and `TilePathResolver` | Screens with UI |
| `EventBus`, `SimulationController`, `IsoProjection` | Advancing entities along their route |

The types on the left are ordinary classes that a test can create directly.

Two limits follow from the current API:

- Only the running scene advances entity movement. A test can check that a controller started the expected route through `isMoving`, `movementSpeed`, and `remainingPath`. It cannot let time pass for the entity. Use `teleport` to place the entity at its destination, which also ends the route.
- `SimulationController` can be paused and scaled in a test, but the conversion from real to simulation time belongs to the engine. Pass simulation deltas directly to the game systems instead.

Strata does not provide a headless scene or test fixtures.

## Structure game code for tests

Keep rules and controllers independent of `StrataGame` and `strata`. Pass them the types they need, such as `World`, `PlacementController`, or `EventBus`, as in [Building a Game](Building-a-Game.md). The game class then only connects input, updates, and presentation.

## Example

This test covers the construction tool and the workers of [Building a Game](Building-a-Game.md). It needs a test dependency in the build script:

```kotlin
dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}
```

```kotlin
package example.outpost

import com.mefabc24.strata.event.EventBus
import com.mefabc24.strata.placement.PlacementController
import com.mefabc24.strata.world.EntityPosition
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OutpostRulesTest {
    // A river with a crossing at y = 0.
    private val world = World(8, 8) { x, y ->
        GroundTile(if (x == 4 && y > 0) Ground.WATER else Ground.GRASS)
    }
    private val events = EventBus()
    private val economy = Economy(gold = 60)
    private val placement = PlacementController(
        world = world,
        rejectionFor = BuildRules(world, economy)::rejectionFor
    )
    private val buildTool = BuildTool(placement, economy, events)

    @Test
    fun `placing a building spends gold and reports it`() {
        val placed = mutableListOf<BuildingPlaced>()
        events.subscribe<BuildingPlaced> { placed += it }

        buildTool.select(::Workshop)
        buildTool.placeAt(TilePosition(1, 1))

        assertEquals(10, economy.gold)
        assertEquals(world.getObjectAt(2, 2), placed.single().placed)
    }

    @Test
    fun `refused positions are explained`() {
        buildTool.select(::Hut)
        buildTool.placeAt(TilePosition(4, 3))

        assertEquals(
            "Cannot build on water",
            placement.lastPlacementDiagnostics.single().message()
        )
        assertTrue(world.getObjects().isEmpty())
    }

    @Test
    fun `a worker crosses the river and starts the workshop`() {
        val workshop = Workshop()
        world.place(workshop, 1, 4)
        val worker = world.addEntity(Worker(), EntityPosition.centerOf(TilePosition(6, 4)))
        val production = Production(world, economy, events)
        val jobs = WorkerJobs(world, worker, production)

        jobs.update(0.1f)
        assertTrue(worker.isMoving)
        assertTrue(worker.remainingPath.none { world.isWater(it) })

        worker.teleport(worker.remainingWaypoints.last())
        jobs.update(0.1f)
        assertEquals(WorkshopState.WORKING, workshop.state)

        repeat(60) { production.update(0.1f) }
        assertEquals(WorkshopState.IDLE, workshop.state)
        assertEquals(75, economy.gold)
        assertFalse(worker.isMoving)
    }
}
```

`PlacementController` accepts the same rules as `placement {}`. Call `placement.update(position)` to simulate hovering, then read `currentDiagnostic` and `previews`.

## Checking the presentation

Rendering, picking, and UI need a real application. Start the game with a small prepared world for this, and use the [developer tools](Debugging.md) to show footprints, sprite bounds, picking results, and the render order. `simulation.pause()` together with `simulation.step()` makes individual moments reproducible.
