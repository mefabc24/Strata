package com.mefabc24.strata.render.sprite

/**
 * Placement and size of the sprite used by one visual state.
 *
 * Every property starts with the value configured for the whole registration,
 * so a state changes only what it assigns. Assigning `null` to [width] or
 * [height] returns that dimension to automatic sizing, even if the
 * registration configures a fixed value.
 *
 * The settings affect drawing, sprite bounds and sprite picking. They never
 * change a footprint, a world position or the render order.
 */
class SpriteStateSettings internal constructor(
    /** Horizontal offset from the ground anchor in world units. */
    var offsetX: Float,

    /** Vertical offset from the ground anchor in world units, upwards. */
    var offsetY: Float,

    /** Width in world units before [scale], or null for automatic sizing. */
    var width: Float?,

    /** Height in world units before [scale], or null to keep the aspect ratio. */
    var height: Float?,

    /** Factor applied to the resulting width and height. */
    var scale: Float
) {
    internal fun copy() = SpriteStateSettings(offsetX, offsetY, width, height, scale)

    internal fun validate(state: VisualStateId) {
        require(offsetX.isFinite() && offsetY.isFinite()) {
            "Sprite offsets of visual state $state must be finite."
        }
        require(width.isPositiveOrAutomatic()) {
            "Sprite width of visual state $state must be finite and positive."
        }
        require(height.isPositiveOrAutomatic()) {
            "Sprite height of visual state $state must be finite and positive."
        }
        require(scale.isFinite() && scale > 0f) {
            "Sprite scale of visual state $state must be finite and positive."
        }
    }

    private fun Float?.isPositiveOrAutomatic() =
        this == null || (isFinite() && this > 0f)
}

/** Settings of a registration and of the states that override them. */
internal class SpriteSettingsByState(
    private val defaults: SpriteStateSettings,
    overrides: Map<VisualStateId, SpriteStateSettings.() -> Unit>
) {
    private val states = overrides.mapValues { (state, configure) ->
        defaults.copy().apply(configure).also { it.validate(state) }
    }

    /** Returns the settings of [state], or the defaults if it has none. */
    operator fun get(state: VisualStateId?): SpriteStateSettings =
        states[state] ?: defaults
}
