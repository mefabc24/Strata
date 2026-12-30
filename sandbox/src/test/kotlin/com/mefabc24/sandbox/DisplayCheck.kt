package com.mefabc24.sandbox

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.GL20
import com.mefabc24.strata.desktop.DesktopDisplay
import com.mefabc24.strata.display.Monitor
import com.mefabc24.strata.display.VideoMode
import com.mefabc24.strata.display.WindowMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val FRAMES_PER_STEP = 10

/** Opt-in because it changes the mode of every connected monitor for a moment. */
fun main() {
    val before = DesktopDisplay.monitors
    before.forEach { println("$it\n  decorations ${DesktopDisplay.insetsOn(it)}") }
    val steps = ArrayDeque(before.flatMap(::stepsOn))
    var frames = 0
    var failure: Throwable? = null

    Lwjgl3Application(object : ApplicationAdapter() {
        private var size = 0 to 0

        override fun resize(width: Int, height: Int) {
            size = width to height
        }

        override fun render() {
            Gdx.gl.glClearColor(0.2f, 0.3f, 0.35f, 1f)
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
            if (frames++ % FRAMES_PER_STEP != 0) return
            val step = steps.removeFirstOrNull()
            Gdx.app.postRunnable {
                try {
                    if (step == null) {
                        assertEquals(before, DesktopDisplay.monitors, "The desktop has changed.")
                        println("The desktop is as before.")
                        return@postRunnable Gdx.app.exit()
                    }
                    println("${step.first}: ${short(step.second)}")
                    assertTrue(DesktopDisplay.apply(step.second), "The mode was not applied: ${DesktopDisplay.windowMode}")
                    check(step.second, size)
                } catch (problem: Throwable) {
                    failure = problem
                    Gdx.app.exit()
                }
            }
        }
    }, Lwjgl3ApplicationConfiguration().apply {
        setTitle("Strata display check")
        disableAudio(true)
        setWindowedMode(640, 480)
    })

    failure?.let { throw it }
}

private fun stepsOn(monitor: Monitor): List<Pair<String, WindowMode>> {
    val window = monitor.workArea.centered(1000, 600)
    val windowed = WindowMode.Windowed(window.width, window.height, window.x, window.y)
    val native = monitor.desktopMode
    val smaller = monitor.modes.lastOrNull { it.width < native.width && it.refreshRate == native.refreshRate } ?: native
    val slower = monitor.modes.lastOrNull { it.hasSize(native.width, native.height) && it.refreshRate < native.refreshRate } ?: native
    return listOf(
        "window" to windowed,
        "borderless" to WindowMode.Borderless(monitor),
        "window again" to windowed.copy(isResizable = true),
        "exclusive" to WindowMode.Exclusive(monitor, native),
        "smaller mode" to WindowMode.Exclusive(monitor, smaller),
        "slower mode" to WindowMode.Exclusive(monitor, slower),
        "borderless after exclusive" to WindowMode.Borderless(monitor),
        "exclusive after borderless" to WindowMode.Exclusive(monitor, smaller),
        "window after exclusive" to windowed
    )
}

private fun check(wanted: WindowMode, size: Pair<Int, Int>) {
    val present = DesktopDisplay.windowMode
    assertEquals(Gdx.graphics.width to Gdx.graphics.height, size, "The listener has not heard of the new size.")
    when (wanted) {
        is WindowMode.Windowed -> assertEquals(wanted, present)
        is WindowMode.Borderless -> {
            assertEquals(wanted, present)
            assertEquals(wanted.monitor.area.width to wanted.monitor.area.height, size)
        }
        is WindowMode.Exclusive -> {
            assertEquals(wanted.monitor, assertIs<WindowMode.Exclusive>(present).monitor, "Another monitor or a changed description.")
            assertEquals(wanted.mode.width to wanted.mode.height, size)
        }
    }
    val impossible = VideoMode(123, 45, 6)
    if (wanted is WindowMode.Exclusive) assertFalse(DesktopDisplay.apply(WindowMode.Exclusive(wanted.monitor, impossible)))
}

private fun short(mode: WindowMode): String = when (mode) {
    is WindowMode.Windowed -> "$mode"
    is WindowMode.Borderless -> "borderless on ${mode.monitor.area}"
    is WindowMode.Exclusive -> "${mode.mode} on ${mode.monitor.area}"
}
