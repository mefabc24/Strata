package com.mefabc24.strata.desktop

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.mefabc24.strata.StrataEngine
import com.mefabc24.strata.StrataGame
import com.mefabc24.strata.display.Display
import com.mefabc24.strata.display.WindowMode

/** Basic settings owned by the LWJGL3 desktop backend. */
class DesktopSettings {
    var title: String = "Strata Engine"
        set(value) {
            require(value.isNotBlank()) {
                "Desktop window title must not be blank."
            }

            field = value
        }

    var width: Int = 1280
        set(value) {
            require(value > 0) {
                "Desktop window width must be positive."
            }

            field = value
        }

    var height: Int = 720
        set(value) {
            require(value > 0) {
                "Desktop window height must be positive."
            }

            field = value
        }

    var vsync: Boolean = true

    var foregroundFps: Int = 60
        set(value) {
            require(value >= 0) {
                "Desktop foreground FPS must be non-negative."
            }

            field = value
        }

    /** Whether the user can change the size of the window. Ignored if [windowMode] is set. */
    var resizable: Boolean = true

    /**
     * Chooses how the window opens, once the monitors are known. Replaces [width],
     * [height] and [resizable]. No window exists yet, so only [Display.monitors]
     * and [Display.insetsOn] are available.
     */
    var windowMode: ((Display) -> WindowMode)? = null

    internal fun applyTo(config: Lwjgl3ApplicationConfiguration) {
        config.setTitle(title)
        config.setWindowedMode(width, height)
        config.setResizable(resizable)
        config.useVsync(vsync)
        config.setForegroundFPS(foregroundFps)
    }
}

/** Starts Strata games in an LWJGL3 desktop window. */
object DesktopLauncher {
    /**
     * Opens the window and runs [game]. Returns after the window was closed.
     *
     * [DesktopDisplay] changes the window while the game runs.
     *
     * Create a libGDX application with `StrataEngine(game)` directly for backend
     * options that [DesktopSettings] does not contain.
     */
    fun launch(
        game: StrataGame,
        configure: DesktopSettings.() -> Unit = {}
    ) {
        val settings = DesktopSettings().apply(configure)
        val config = Lwjgl3ApplicationConfiguration()
        settings.applyTo(config)
        settings.windowMode?.let { choose -> DesktopDisplay.configure(config, choose(DesktopDisplay)) }

        Lwjgl3Application(
            StrataEngine(game),
            config
        )
    }
}
