package com.mefabc24.strata.desktop

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.mefabc24.strata.display.WindowMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class DesktopSettingsTest {

    @Test
    fun `defaults describe the standard Strata window`() {
        val settings = DesktopSettings()

        assertEquals("Strata Engine", settings.title)
        assertEquals(1280, settings.width)
        assertEquals(720, settings.height)
        assertEquals(true, settings.vsync)
        assertEquals(60, settings.foregroundFps)
        assertEquals(true, settings.resizable)
        assertEquals(null, settings.windowMode)
    }

    @Test
    fun `invalid window settings are rejected`() {
        assertFailsWith<IllegalArgumentException> {
            DesktopSettings().title = " "
        }

        assertFailsWith<IllegalArgumentException> {
            DesktopSettings().width = 0
        }

        assertFailsWith<IllegalArgumentException> {
            DesktopSettings().height = -1
        }

        assertFailsWith<IllegalArgumentException> {
            DesktopSettings().foregroundFps = -1
        }
    }

    @Test
    fun `settings are applied to the lwjgl configuration`() {
        val settings = DesktopSettings().apply {
            title = "Configured"
            width = 960
            height = 540
            vsync = false
            foregroundFps = 144
            resizable = false
        }

        val config = Lwjgl3ApplicationConfiguration()
        settings.applyTo(config)

        assertEquals("Configured", config.field("title"))
        assertEquals(960, config.field("windowWidth"))
        assertEquals(540, config.field("windowHeight"))
        assertFalse(config.field("vSyncEnabled"))
        assertEquals(144, config.field("foregroundFPS"))
        assertFalse(config.field("windowResizable"))
    }

    @Test
    fun `a window opens with its size, position and restriction`() {
        val config = Lwjgl3ApplicationConfiguration()
        DesktopDisplay.configure(config, WindowMode.Windowed(1600, 900, -1200, 40))

        assertEquals(1600, config.field("windowWidth"))
        assertEquals(900, config.field("windowHeight"))
        assertEquals(-1200, config.field("windowX"))
        assertEquals(40, config.field("windowY"))
        assertFalse(config.field("windowResizable"))
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> Any.field(name: String): T {
        var type: Class<*>? = javaClass

        while (type != null) {
            val field = runCatching {
                type.getDeclaredField(name)
            }.getOrNull()

            if (field != null) {
                field.isAccessible = true
                return field.get(this) as T
            }

            type = type.superclass
        }

        error("Field '$name' was not found.")
    }
}
