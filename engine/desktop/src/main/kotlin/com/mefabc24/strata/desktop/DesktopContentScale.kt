package com.mefabc24.strata.desktop

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics
import org.lwjgl.glfw.GLFW

/**
 * OS content scale for the current LWJGL3 window. This is neither physical
 * density nor the framebuffer ratio. Strata never applies it automatically.
 */
data class DesktopContentScale(val x: Float, val y: Float) {
    companion object {
        /**
         * Query on the desktop application thread while the window is alive.
         * Query again after monitor changes. Returns null without a usable window.
         */
        fun current(): DesktopContentScale? {
            val graphics = Gdx.graphics as? Lwjgl3Graphics ?: return null
            val window = graphics.window.windowHandle
            if (window == 0L) return null
            val x = FloatArray(1)
            val y = FloatArray(1)
            GLFW.glfwGetWindowContentScale(window, x, y)
            return validated(x[0], y[0])
        }

        internal fun validated(x: Float, y: Float): DesktopContentScale? =
            if (x.isFinite() && y.isFinite() && x > 0f && y > 0f) DesktopContentScale(x, y)
            else null
    }
}
