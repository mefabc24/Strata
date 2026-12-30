package com.mefabc24.strata.desktop

import com.mefabc24.strata.display.VideoMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VideoModesTest {

    @Test
    fun `modes are sorted and listed once for all color depths`() {
        val small = VideoMode(1280, 720, 60)
        val slow = VideoMode(1920, 1080, 60)
        val fast = VideoMode(1920, 1080, 144)

        assertEquals(listOf(small, slow, fast), sortedModes(listOf(fast, slow, small, fast, small)))
    }

    @Test
    fun `a rate that the platform rounds differently is still the same mode`() {
        assertTrue(matches(VideoMode(1920, 1080, 59), VideoMode(1920, 1080, 60)))
        assertFalse(matches(VideoMode(1920, 1080, 50), VideoMode(1920, 1080, 60)))
        assertFalse(matches(VideoMode(1920, 1200, 60), VideoMode(1920, 1080, 60)))
    }
}
