package com.mefabc24.strata.display

/**
 * Rectangle on the desktop that all monitors share.
 *
 * Coordinates count in window units, as reported by the platform. X points
 * right and Y points down. Monitors to the left of or above the primary one
 * have negative positions.
 */
data class DesktopArea(val x: Int, val y: Int, val width: Int, val height: Int) {
    val right: Int get() = x + width
    val bottom: Int get() = y + height

    operator fun contains(other: DesktopArea): Boolean =
        other.x >= x && other.y >= y && other.right <= right && other.bottom <= bottom

    /** Number of square units that both areas cover. */
    fun overlap(other: DesktopArea): Long {
        val width = minOf(right, other.right) - maxOf(x, other.x)
        val height = minOf(bottom, other.bottom) - maxOf(y, other.y)
        return if (width <= 0 || height <= 0) 0L else width.toLong() * height
    }

    /**
     * Area of the given size in the middle of this one. A larger area begins at
     * the upper left corner, so that a title bar remains within reach.
     */
    fun centered(width: Int, height: Int): DesktopArea = DesktopArea(
        x + ((this.width - width) / 2).coerceAtLeast(0),
        y + ((this.height - height) / 2).coerceAtLeast(0),
        width,
        height
    )

    /** Moves [other] into this area by the shortest way. A larger one begins at the upper left corner. */
    fun confine(other: DesktopArea): DesktopArea = other.copy(
        x = minOf(other.x, right - other.width).coerceAtLeast(x),
        y = minOf(other.y, bottom - other.height).coerceAtLeast(y)
    )

    /** This area enlarged by the borders in [insets]. */
    operator fun plus(insets: WindowInsets): DesktopArea = DesktopArea(
        x - insets.left,
        y - insets.top,
        width + insets.horizontal,
        height + insets.vertical
    )

    /** What the borders in [insets] leave of this area. */
    operator fun minus(insets: WindowInsets): DesktopArea = DesktopArea(
        x + insets.left,
        y + insets.top,
        (width - insets.horizontal).coerceAtLeast(0),
        (height - insets.vertical).coerceAtLeast(0)
    )
}

/** Space that the platform adds around the content of a window, such as its title bar. */
data class WindowInsets(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val horizontal: Int get() = left + right
    val vertical: Int get() = top + bottom

    companion object {
        val NONE = WindowInsets(0, 0, 0, 0)
    }
}
