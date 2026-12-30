package com.mefabc24.strata.display

/** Resolution and refresh rate in Hz that a monitor can show. */
data class VideoMode(val width: Int, val height: Int, val refreshRate: Int) {
    init {
        require(width > 0 && height > 0 && refreshRate >= 0) {
            "A video mode needs a positive size and no negative refresh rate."
        }
    }

    fun hasSize(width: Int, height: Int): Boolean = this.width == width && this.height == height
}

/**
 * State of a connected monitor at the moment of the query.
 *
 * Two monitors can have the same [name]. Only their [area] tells them apart,
 * and neither value is guaranteed to survive a change of the hardware.
 *
 * @property area place of the monitor on the desktop.
 * @property workArea part of [area] that bars and docks of the platform leave free.
 * @property contentScale enlargement that the user has chosen in the platform settings, where 1 is none.
 * @property desktopMode mode of the desktop. An exclusive window does not change this value.
 * @property modes everything an exclusive window can use, without duplicates, from the smallest to the largest.
 */
data class Monitor(
    val name: String,
    val area: DesktopArea,
    val workArea: DesktopArea,
    val contentScale: Float,
    val desktopMode: VideoMode,
    val modes: List<VideoMode>,
    val isPrimary: Boolean
)

/** How a window appears on the desktop. */
sealed interface WindowMode {

    /**
     * Decorated window.
     *
     * @property width width of the content in window units, without the decorations.
     * @property x left edge of the content on the desktop. Without a position, the
     * window is centered on the monitor it lies on. A reported mode has none while
     * the window is minimized or the platform keeps the position to itself.
     * @property isResizable whether the user can change the size.
     */
    data class Windowed(
        val width: Int,
        val height: Int,
        val x: Int? = null,
        val y: Int? = null,
        val isResizable: Boolean = false
    ) : WindowMode {
        init {
            require(width > 0 && height > 0) { "A window needs a positive size." }
            require((x == null) == (y == null)) { "A window needs both coordinates or none." }
        }
    }

    /** Covers [monitor] without decorations and keeps the mode of the desktop. */
    data class Borderless(val monitor: Monitor) : WindowMode

    /** Owns [monitor] and switches it to [mode], one of [Monitor.modes]. */
    data class Exclusive(val monitor: Monitor, val mode: VideoMode) : WindowMode
}

/**
 * Monitors of the desktop, and the window of the game on them.
 *
 * Backends implement this interface. Strata decides nothing about it: which
 * modes a game offers, stores, or falls back to is up to the game. Use it on the
 * render thread. [monitors] always asks the platform, so a game can compare the
 * result from time to time to notice changes.
 *
 * Vertical synchronization and frame limits belong to `Gdx.graphics`. Set the
 * synchronization again after [apply], because some drivers forget it together
 * with the old mode.
 */
interface Display {
    /** All connected monitors, the primary one first. */
    val monitors: List<Monitor>

    /** Present state of the window, which the user or the platform can also change. */
    val windowMode: WindowMode

    /** Monitor that shows most of the window. */
    val monitor: Monitor

    /** Decorations that a window which cannot be resized has on [monitor]. */
    fun insetsOn(monitor: Monitor): WindowInsets

    /**
     * Changes the window and returns whether it now has the requested [mode].
     *
     * After a failure, the window can be in any state, so apply a mode that has
     * worked before. Resizes the game before it returns, and can render a frame
     * for that. Call it between two frames, for example with `postRunnable`.
     */
    fun apply(mode: WindowMode): Boolean
}
