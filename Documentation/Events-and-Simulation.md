# Events and simulation

`strata.events` lets systems react to each other without direct references. `strata.simulation` controls how fast game time passes. Both are shared by all worlds and screens of one runtime.

## Events

An event is any object of the game. Data classes work well:

```kotlin
data class BuildingPlaced(val placed: PlacedObject)

val subscription = strata.events.subscribe<BuildingPlaced> { event ->
    strata.audio.playSound(GameSound.PLACE)
}

strata.events.publish(BuildingPlaced(placed))
subscription.unsubscribe()
```

- `publish` calls all listeners immediately, in the order of their registration, and returns afterwards. There is no queue. An exception in a listener reaches the publisher and stops the remaining listeners.
- Listeners receive events of exactly the subscribed class. Subscribing to a base class or interface does not deliver its subclasses.
- Listeners may subscribe, unsubscribe, or publish during a call. Changes to the subscriptions apply to the next event.
- The bus is not thread-safe. Use it on the rendering thread, like the rest of the runtime.

`observe { event -> ... }` receives every event regardless of its class, after the typed listeners. It is meant for logging and diagnostics.

### Lifetime of subscriptions

The bus exists as long as the scene and keeps every listener until `unsubscribe()` is called. Listeners that belong to something shorter-lived, such as a screen, have to be removed with it:

```kotlin
val subscriptions = mutableListOf<EventSubscription>()

strata.screens.register("gameplay") {
    onActivate {
        subscriptions += strata.events.subscribe<BuildingPlaced> { showNotice("Built") }
    }
    onDeactivate {
        subscriptions.forEach(EventSubscription::unsubscribe)
        subscriptions.clear()
    }
}
```

`unsubscribe()` may be called more than once. `clear()` removes the listeners of everyone, including the Event Bus monitor of the developer tools, so it is rarely the right choice.

### Engine and game events

Strata does not publish events for world changes, input, or placement. All events come from the game, or from another place that the game connects to the bus. The callbacks `onObjectsPlaced` and `onEntitySpawned` in `debug { tools { ... } }` report changes made with developer tools; a game can publish its own events there so that both ways of building behave the same.

To notice world changes without events, compare `world.objectVersion` and `world.entityVersion` with the last seen values.

A game that wants to keep its logic independent of `strata` can also create its own `EventBus()`. It behaves the same, but the developer tools do not show its events.

## Real time and simulation time

Every frame has two deltas:

| | Real time | Simulation time |
| --- | --- | --- |
| Hook | `updateRealTime(realDelta)` | `updateGame(simulationDelta)` |
| Value | Unscaled frame time | `realDelta × timeScale`, or `0` while paused |
| Used by Strata for | Camera, hover, placement previews, UI | Entity movement, world animations |
| Use it for | HUD, menus, notifications | AI, production, economy, day cycles |

One frame runs in this order:

1. libGDX delivers input events, so UI callbacks and world bindings run first.
2. Entities move, then camera, hover, and placement preview are updated.
3. The visible UI is updated.
4. `updateRealTime`, then `updateGame`.
5. The world and UI are rendered.

`updateGame` is also called while the simulation is paused, with a delta of zero.

## Pause and game speed

```kotlin
strata.simulation.pause()
strata.simulation.resume()
strata.simulation.togglePause()

strata.simulation.timeScale = 3f
strata.simulation.resetTimeScale()
```

`timeScale` must be finite and greater than zero; use `pause()` instead of zero. Pausing keeps the time scale, so the game resumes at the same speed. `paused`, `timeScale`, `lastRealDelta`, and `lastSimulationDelta` can be read at any time.

`step()` advances a paused simulation by exactly 1/60 second in the next frame, independent of `timeScale`. It has no effect while the simulation is running, and several calls before the next frame count as one step.

The simulation controls of the [developer tools](Debugging.md) operate on the same object. Simulated worlds other than the active one are controlled by [`inactiveWorldPolicy`](Screens-and-Worlds.md#register-worlds).

## Fixed simulation steps

The simulation delta varies with the frame rate and grows with `timeScale`. Rules that depend on the step size, or that must produce the same result on every computer, should use fixed steps. Accumulate the delta in game code:

```kotlin
class FixedStepClock(
    private val step: Float,
    private val maxStepsPerFrame: Int = 8
) {
    private var accumulated = 0f

    fun advance(simulationDelta: Float, update: (Float) -> Unit) {
        accumulated += simulationDelta
        var steps = 0
        while (accumulated >= step && steps < maxStepsPerFrame) {
            update(step)
            accumulated -= step
            steps++
        }
        // Drops time instead of falling further behind after a long frame.
        if (steps == maxStepsPerFrame) accumulated = 0f
    }
}
```

```kotlin
private val clock = FixedStepClock(step = 0.1f)

override fun updateGame(simulationDelta: Float) {
    clock.advance(simulationDelta) { step -> economy.update(step) }
}
```

Choose `maxStepsPerFrame` high enough for the fastest game speed. Pause, `step()`, and `timeScale` keep working because the clock consumes simulation time.

Entity movement always uses the variable delta of the frame. This does not change the route or the final position, because movement crosses several waypoints in one update if necessary. The moment of arrival is still only as precise as one frame.

See [Testing](Testing.md) for running such logic without a window.
