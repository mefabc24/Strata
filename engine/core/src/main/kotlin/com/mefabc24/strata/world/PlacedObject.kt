package com.mefabc24.strata.world

import com.badlogic.gdx.graphics.Color

/**
 * A [Placeable] at a position in a world.
 *
 * [World.place] creates and registers instances. An instance created directly is
 * not part of any world, but can be used to calculate [occupiedTiles].
 *
 * [x] and [y] are the placement origin of the footprint, which is not
 * necessarily its smallest coordinate. Change them with [World.relocate].
 */
class PlacedObject(
    val placeable: Placeable,
    x: Int,
    y: Int
) {
    var x: Int = x
        internal set
    var y: Int = y
        internal set

    private var storedTint: Color? = null

    /**
     * Color multiplied with the sprite of this object, or null for its default
     * appearance.
     *
     * White changes nothing, other colors darken the remaining channels, and an
     * alpha below one makes the sprite translucent. Scene lighting is applied
     * on top. The tint stays when the visual state changes or the object is
     * relocated.
     *
     * Only the drawn color changes: picking, sprite bounds, occupied tiles and
     * the render order are unaffected, even for a fully transparent tint.
     * Placement previews use the colors of their preview style instead.
     *
     * Colors are copied when they are assigned and when they are read, so
     * changing a color object afterwards has no effect. Components are limited
     * to the range from zero to one.
     */
    var tint: Color?
        get() = storedTint?.cpy()
        set(value) {
            storedTint = value?.let { color ->
                require(
                    color.r.isFinite() && color.g.isFinite() &&
                        color.b.isFinite() && color.a.isFinite()
                ) {
                    "Object tint components must be finite."
                }
                (storedTint ?: Color()).set(color).clamp()
            }
        }

    /** The current [tint] without a defensive copy. Must not be modified. */
    internal val renderTint: Color?
        get() = storedTint

    /**
     * Returns the world positions of all tiles occupied by this object.
     */
    fun occupiedTiles(): Set<TilePosition> {
        val origin = placeable.footprint.origin

        return placeable.footprint.offsets.mapTo(mutableSetOf()) { offset ->
            TilePosition(
                x = x + offset.x - origin.x,
                y = y + offset.y - origin.y
            )
        }
    }
}
