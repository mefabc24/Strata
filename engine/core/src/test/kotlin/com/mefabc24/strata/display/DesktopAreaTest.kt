package com.mefabc24.strata.display

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopAreaTest {
    private val left = DesktopArea(-1920, 0, 1920, 1080)

    @Test
    fun `an area contains only what lies completely inside`() {
        assertTrue(left in left)
        assertTrue(DesktopArea(-100, 0, 100, 100) in left)
        assertFalse(DesktopArea(-100, 0, 101, 100) in left)
        assertFalse(DesktopArea(-100, -1, 100, 100) in left)
    }

    @Test
    fun `areas that only touch do not overlap`() {
        assertEquals(0, left.overlap(DesktopArea(0, 0, 500, 500)))
        assertEquals(50L * 500, left.overlap(DesktopArea(-50, 0, 500, 500)))
        assertEquals(0, left.overlap(DesktopArea(-50, 2000, 500, 500)))
    }

    @Test
    fun `a centered area that is too large begins at the upper left corner`() {
        assertEquals(DesktopArea(-1460, 240, 1000, 600), left.centered(1000, 600))
        assertEquals(DesktopArea(-1920, 0, 2500, 1300), left.centered(2500, 1300))
    }

    @Test
    fun `an area is confined by the shortest way`() {
        assertEquals(DesktopArea(-1920, 480, 800, 600), left.confine(DesktopArea(-5000, 900, 800, 600)))
        assertEquals(DesktopArea(-800, 100, 800, 600), left.confine(DesktopArea(300, 100, 800, 600)))
        assertEquals(DesktopArea(-1920, 0, 3000, 1200), left.confine(DesktopArea(0, 0, 3000, 1200)))
        assertEquals(DesktopArea(-900, 20, 800, 600), left.confine(DesktopArea(-900, 20, 800, 600)))
    }

    @Test
    fun `insets enlarge and reduce an area`() {
        val insets = WindowInsets(8, 31, 8, 8)
        assertEquals(DesktopArea(92, 69, 816, 639), DesktopArea(100, 100, 800, 600) + insets)
        assertEquals(DesktopArea(100, 100, 800, 600), DesktopArea(100, 100, 800, 600) + insets - insets)
        assertEquals(0, (DesktopArea(0, 0, 10, 10) - insets).width)
    }

    @Test
    fun `modes without a sensible size are rejected`() {
        assertFailsWith<IllegalArgumentException> { VideoMode(0, 720, 60) }
        assertFailsWith<IllegalArgumentException> { VideoMode(1280, 720, -1) }
        assertFailsWith<IllegalArgumentException> { WindowMode.Windowed(0, 720) }
        assertFailsWith<IllegalArgumentException> { WindowMode.Windowed(1280, 720, x = 5) }
    }
}
