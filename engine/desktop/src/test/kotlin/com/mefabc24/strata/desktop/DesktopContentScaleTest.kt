package com.mefabc24.strata.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopContentScaleTest {
    @Test
    fun noDesktopWindowOrInvalidAxisMeansUnknownScale() {
        assertNull(DesktopContentScale.current())
        for (invalid in listOf(-1f, 0f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertNull(DesktopContentScale.validated(invalid, 1f))
            assertNull(DesktopContentScale.validated(1f, invalid))
        }
    }

    @Test
    fun preservesBothAxesWithoutApplyingAnyScalePolicy() {
        assertEquals(DesktopContentScale(1.25f, 1.5f), DesktopContentScale.validated(1.25f, 1.5f))
        assertEquals(DesktopContentScale(0.9f, 2.1f), DesktopContentScale.validated(0.9f, 2.1f))
    }
}
