# Display and window

`Display` describes the monitors of the desktop and changes the window of the game. Its types live in `com.mefabc24.strata.display` of `engine:core`, so platform-independent code can use them. `DesktopDisplay` in `engine:desktop` implements it for the LWJGL3 backend. Pass it to the game from the desktop entry point:

```kotlin
fun main() = DesktopLauncher.launch(MyGame(DesktopDisplay)) {
    title = "My Game"
    windowMode = { display -> WindowMode.Borderless(display.monitors.first()) }
}
```

`windowMode` is optional. It lets the window open in its final mode, and replaces `width`, `height`, and `resizable`. No window exists while it runs, so it can only use `monitors` and `insetsOn`.

Strata does not decide which modes a game offers, stores, or returns to after a failure.

## Monitors

`display.monitors` asks the platform every time and lists the primary monitor first. Compare the result with an earlier one to notice a monitor that was connected, removed, or changed.

| Property | Meaning |
| --- | --- |
| `name` | Name from the platform. Different monitors can share it |
| `area`, `workArea` | Place on the desktop, with and without bars and docks |
| `contentScale` | Enlargement that the user has chosen in the platform settings |
| `desktopMode` | Resolution and refresh rate of the desktop, also while the game uses another mode |
| `modes` | Everything an exclusive window can use, sorted and without duplicates |

Positions count in window units with Y pointing down. Monitors left of or above the primary one have negative positions.

## Window modes

| Mode | Behavior |
| --- | --- |
| `WindowMode.Windowed` | Decorated window. Without a position, it is centered on its monitor. `isResizable` is false by default |
| `WindowMode.Borderless` | Covers a monitor and keeps the mode of the desktop |
| `WindowMode.Exclusive` | Switches a monitor to one of its `modes`. The desktop returns to its own mode when the window leaves the monitor, is minimized, or closes |

```kotlin
val previous = display.windowMode
Gdx.app.postRunnable {
    if (!display.apply(WindowMode.Exclusive(monitor, mode))) display.apply(previous)
    Gdx.graphics.setVSync(true)
}
```

`apply` returns whether the window now has the requested mode. It resizes the game before it returns and can render a frame while doing so, so call it between two frames. Set vertical synchronization again afterwards, because some drivers forget it.

The size of a `Windowed` mode does not include the decorations. `insetsOn(monitor)` returns their size, and `monitor.workArea - insets` is the room for the content:

```kotlin
val room = monitor.workArea - display.insetsOn(monitor)
val fits = sizes.filter { it.width <= room.width && it.height <= room.height }
```

`DesktopArea` also centers, confines, and compares areas, for example to bring a window back that lies on a removed monitor.

## Platforms

On Windows, a borderless window is an ordinary window without decorations, and other programs can appear above it. On macOS and Linux it uses the full screen of the platform in the mode of the desktop. Wayland neither reports nor changes the position of a window, and does not switch the mode of a monitor.

`./gradlew :sandbox:displayCheck` switches every connected monitor through all modes and checks that the desktop returns. The monitors flicker while it runs.
