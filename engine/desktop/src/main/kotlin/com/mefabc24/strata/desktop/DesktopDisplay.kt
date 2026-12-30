package com.mefabc24.strata.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Input
import com.mefabc24.strata.display.DesktopArea
import com.mefabc24.strata.display.Display
import com.mefabc24.strata.display.Monitor
import com.mefabc24.strata.display.VideoMode
import com.mefabc24.strata.display.WindowInsets
import com.mefabc24.strata.display.WindowMode
import org.lwjgl.glfw.GLFW
import org.lwjgl.glfw.GLFWVidMode
import kotlin.math.abs

/**
 * [Display] of the LWJGL3 backend, for its main window.
 *
 * There is only one because GLFW is shared by the whole process. [monitors] and
 * [insetsOn] already work before a window exists. Everything else needs one.
 *
 * On Windows, a borderless window is an ordinary one without decorations, so
 * other programs can appear above it. Elsewhere it uses the full screen of the
 * platform in the mode of the desktop, because docks and menu bars would
 * otherwise stay above it.
 */
object DesktopDisplay : Display {

    /** Monitors before the window took one of them over, which changes what GLFW reports. */
    private val untouched = HashMap<Long, Monitor>()

    /** Whether a window with the full screen of the platform stands for a borderless one. */
    private var isBorderless = false

    /** Decorations by the scale of the monitor, because measuring them needs a window. */
    private val insets = HashMap<Float, WindowInsets>()

    private val x = IntArray(1)
    private val y = IntArray(1)
    private val width = IntArray(1)
    private val height = IntArray(1)

    private val window: Long
        get() = checkNotNull(Gdx.graphics as? Lwjgl3Graphics) {
            "The desktop display needs a running LWJGL3 application."
        }.window.windowHandle

    private val coversWithWindow: Boolean
        get() = GLFW.glfwGetPlatform() == GLFW.GLFW_PLATFORM_WIN32

    private val hasPositions: Boolean
        get() = GLFW.glfwGetPlatform() != GLFW.GLFW_PLATFORM_WAYLAND

    // --- Monitors ---

    override val monitors: List<Monitor>
        get() {
            // GLFW itself ends the full screen if its monitor disappears.
            val graphics = Gdx.graphics as? Lwjgl3Graphics
            if (graphics != null && GLFW.glfwGetWindowMonitor(graphics.window.windowHandle) == 0L) untouched.clear()
            return handles().map(::describe)
        }

    override val monitor: Monitor
        get() = describe(currentHandle())

    /** GLFW puts the primary monitor first. */
    private fun handles(): List<Long> {
        // Also initializes GLFW if the application does not run yet.
        Lwjgl3ApplicationConfiguration.getMonitors()
        val pointers = GLFW.glfwGetMonitors() ?: return emptyList()
        return List(pointers.limit()) { pointers.get(it) }
    }

    private fun describe(handle: Long): Monitor {
        untouched[handle]?.let { return it }
        val scaleX = FloatArray(1)
        val scaleY = FloatArray(1)
        val mode = checkNotNull(GLFW.glfwGetVideoMode(handle)) { "The monitor has no video mode." }
        GLFW.glfwGetMonitorPos(handle, x, y)
        val area = DesktopArea(x[0], y[0], mode.width(), mode.height())
        GLFW.glfwGetMonitorWorkarea(handle, x, y, width, height)
        val workArea = DesktopArea(x[0], y[0], width[0], height[0])
        GLFW.glfwGetMonitorContentScale(handle, scaleX, scaleY)
        val modes = GLFW.glfwGetVideoModes(handle)
        return Monitor(
            name = GLFW.glfwGetMonitorName(handle).orEmpty(),
            area = area,
            workArea = if (workArea.width > 0 && workArea.height > 0) workArea else area,
            contentScale = DesktopContentScale.validated(scaleX[0], scaleY[0])?.y ?: 1f,
            desktopMode = mode.toVideoMode(),
            modes = sortedModes((0 until (modes?.limit() ?: 0)).map { modes!!.get(it).toVideoMode() }),
            isPrimary = handle == GLFW.glfwGetPrimaryMonitor()
        )
    }

    private fun GLFWVidMode.toVideoMode() = VideoMode(width(), height(), refreshRate().coerceAtLeast(0))

    private fun handleOf(monitor: Monitor): Long? = handles().firstOrNull {
        val present = describe(it)
        present.name == monitor.name && present.area == monitor.area
    }

    private fun currentHandle(): Long {
        val fullscreen = GLFW.glfwGetWindowMonitor(window)
        if (fullscreen != 0L) return fullscreen
        val content = contentArea()
        return handles().maxBy { describe(it).area.overlap(content) }
    }

    override fun insetsOn(monitor: Monitor): WindowInsets = insets.getOrPut(monitor.contentScale) { measureInsets(monitor) }

    /** The scale of a monitor also applies to decorations, so only a window that lies there shows their size. */
    private fun measureInsets(monitor: Monitor): WindowInsets {
        handles()
        GLFW.glfwDefaultWindowHints()
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE)
        GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE)
        GLFW.glfwWindowHint(GLFW.GLFW_RESIZABLE, GLFW.GLFW_FALSE)
        GLFW.glfwWindowHint(GLFW.GLFW_CLIENT_API, GLFW.GLFW_NO_API)
        val probe = GLFW.glfwCreateWindow(PROBE_SIZE, PROBE_SIZE, "", 0L, 0L)
        GLFW.glfwDefaultWindowHints()
        if (probe == 0L) return WindowInsets.NONE
        try {
            val place = monitor.workArea.centered(PROBE_SIZE, PROBE_SIZE)
            if (hasPositions) GLFW.glfwSetWindowPos(probe, place.x, place.y)
            val left = IntArray(1)
            val top = IntArray(1)
            GLFW.glfwGetWindowFrameSize(probe, left, top, width, height)
            return WindowInsets(left[0], top[0], width[0], height[0])
        } finally {
            GLFW.glfwDestroyWindow(probe)
        }
    }

    // --- Window ---

    override val windowMode: WindowMode
        get() {
            val handle = GLFW.glfwGetWindowMonitor(window)
            if (handle != 0L) {
                val monitor = describe(handle)
                val mode = GLFW.glfwGetVideoMode(handle)?.toVideoMode() ?: monitor.desktopMode
                return if (isBorderless) WindowMode.Borderless(monitor) else WindowMode.Exclusive(monitor, mode)
            }
            if (!has(GLFW.GLFW_DECORATED)) return WindowMode.Borderless(monitor)
            val area = contentArea()
            val isPlaced = hasPositions && !has(GLFW.GLFW_ICONIFIED)
            return WindowMode.Windowed(
                area.width.coerceAtLeast(1), area.height.coerceAtLeast(1),
                area.x.takeIf { isPlaced }, area.y.takeIf { isPlaced }, has(GLFW.GLFW_RESIZABLE)
            )
        }

    private fun has(attribute: Int) = GLFW.glfwGetWindowAttrib(window, attribute) == GLFW.GLFW_TRUE

    private fun set(attribute: Int, value: Boolean) =
        GLFW.glfwSetWindowAttrib(window, attribute, if (value) GLFW.GLFW_TRUE else GLFW.GLFW_FALSE)

    private fun contentArea(): DesktopArea {
        GLFW.glfwGetWindowPos(window, x, y)
        GLFW.glfwGetWindowSize(window, width, height)
        return DesktopArea(x[0], y[0], width[0], height[0])
    }

    override fun apply(mode: WindowMode): Boolean {
        // Keys and buttons that are held during the change would otherwise never be released.
        (Gdx.input as? Lwjgl3Input)?.resetPollingStates()
        return when (mode) {
            is WindowMode.Windowed -> show(mode)
            is WindowMode.Borderless -> cover(mode.monitor)
            is WindowMode.Exclusive -> takeOver(mode.monitor, mode.mode)
        }
    }

    private fun show(mode: WindowMode.Windowed): Boolean {
        val home = monitor
        val x = mode.x
        val y = mode.y
        val area = if (x != null && y != null) DesktopArea(x, y, mode.width, mode.height)
        else (home.workArea - insetsOn(home)).centered(mode.width, mode.height)
        set(GLFW.GLFW_DECORATED, true)
        set(GLFW.GLFW_RESIZABLE, mode.isResizable)
        return place(area)
    }

    private fun cover(monitor: Monitor): Boolean {
        if (!coversWithWindow) return takeOver(monitor, monitor.desktopMode).also { isBorderless = it }
        if (handleOf(monitor) == null) return false
        set(GLFW.GLFW_DECORATED, false)
        return place(monitor.area)
    }

    private fun takeOver(monitor: Monitor, mode: VideoMode): Boolean {
        val handle = handleOf(monitor) ?: return false
        if (mode !in monitor.modes && mode != monitor.desktopMode) return false
        if (GLFW.glfwGetWindowMonitor(window) != handle) {
            // A window that changes the monitor first returns the other one, whose old description is then valid again.
            release()
            handles().associateWithTo(untouched, ::describe)
        }
        isBorderless = false
        GLFW.glfwSetWindowMonitor(window, handle, 0, 0, mode.width, mode.height, mode.refreshRate)
        val present = GLFW.glfwGetVideoMode(handle)?.toVideoMode()
        return GLFW.glfwGetWindowMonitor(window) == handle && present != null && matches(present, mode)
    }

    /** Gives a monitor back to the desktop. The window keeps its place until it gets another one. */
    private fun release() {
        untouched.clear()
        isBorderless = false
        if (GLFW.glfwGetWindowMonitor(window) == 0L) return
        val area = contentArea()
        GLFW.glfwSetWindowMonitor(window, 0L, area.x, area.y, area.width, area.height, GLFW.GLFW_DONT_CARE)
    }

    private fun place(area: DesktopArea): Boolean {
        release()
        if (has(GLFW.GLFW_MAXIMIZED) || has(GLFW.GLFW_ICONIFIED)) GLFW.glfwRestoreWindow(window)
        // The platform can adjust the size when a window arrives at a monitor with another scale.
        repeat(2) {
            if (hasPositions) GLFW.glfwSetWindowPos(window, area.x, area.y)
            GLFW.glfwSetWindowSize(window, area.width, area.height)
        }
        if (hasPositions) GLFW.glfwSetWindowPos(window, area.x, area.y)
        return contentArea().let { it.width == area.width && it.height == area.height }
    }

    // --- Start ---

    /** Lets the window open in [mode] at once, instead of changing it afterwards. */
    internal fun configure(config: Lwjgl3ApplicationConfiguration, mode: WindowMode) {
        when (mode) {
            is WindowMode.Windowed -> {
                config.setWindowedMode(mode.width, mode.height)
                config.setResizable(mode.isResizable)
                val (x, y) = mode.x to mode.y
                if (x != null && y != null) config.setWindowPosition(x, y)
            }
            is WindowMode.Borderless -> {
                if (!coversWithWindow) {
                    isBorderless = configureFullscreen(config, mode.monitor, mode.monitor.desktopMode)
                    return
                }
                config.setDecorated(false)
                config.setWindowedMode(mode.monitor.area.width, mode.monitor.area.height)
                config.setWindowPosition(mode.monitor.area.x, mode.monitor.area.y)
            }
            is WindowMode.Exclusive -> configureFullscreen(config, mode.monitor, mode.mode)
        }
    }

    private fun configureFullscreen(config: Lwjgl3ApplicationConfiguration, monitor: Monitor, mode: VideoMode): Boolean {
        val index = handles().indexOf(handleOf(monitor))
        val target = Lwjgl3ApplicationConfiguration.getMonitors().getOrNull(index) ?: return false
        val modes = Lwjgl3ApplicationConfiguration.getDisplayModes(target) + Lwjgl3ApplicationConfiguration.getDisplayMode(target)
        val chosen = modes.firstOrNull { it.width == mode.width && it.height == mode.height && it.refreshRate == mode.refreshRate } ?: return false
        handles().associateWithTo(untouched, ::describe)
        config.setFullscreenMode(chosen)
        return true
    }

    private const val PROBE_SIZE = 200
}

/** GLFW lists a mode once for every color depth. */
internal fun sortedModes(modes: List<VideoMode>): List<VideoMode> =
    modes.distinct().sortedWith(compareBy(VideoMode::width, VideoMode::height, VideoMode::refreshRate))

/** Platforms round rates like 59.94 Hz differently for the list of modes and for the present one. */
internal fun matches(present: VideoMode, wanted: VideoMode): Boolean =
    present.hasSize(wanted.width, wanted.height) && abs(present.refreshRate - wanted.refreshRate) <= 1
