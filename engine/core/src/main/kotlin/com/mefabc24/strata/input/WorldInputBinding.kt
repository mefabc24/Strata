package com.mefabc24.strata.input

import com.mefabc24.strata.iso.ObjectPickingMode
import com.mefabc24.strata.iso.EntityPickingMode
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.WorldEntity

/**
 * Describes an input event that can trigger a binding.
 */
sealed interface WorldInputTrigger {

    data class MouseDown(
        val button: Int
    ) : WorldInputTrigger

    data class MouseDrag(
        val button: Int
    ) : WorldInputTrigger

    /** Triggered when a mouse button is released. */
    data class MouseUp(
        val button: Int
    ) : WorldInputTrigger

    data class KeyDown(
        val key: Int
    ) : WorldInputTrigger
}

/**
 * Connects an input event to a game-defined action.
 *
 * Bindings are evaluated in their registration order after all UI.
 * Returning true consumes the input event. Returning false passes it on to the
 * next binding and finally to the camera.
 *
 * Actions and [enabled] run when an event arrives, so they may use controllers
 * that do not exist yet during configuration.
 */
sealed interface WorldInputBinding {

    val trigger: WorldInputTrigger

    val enabled: () -> Boolean

    /** Picks an existing world tile before invoking the action. */
    class Tile(
        override val trigger: WorldInputTrigger,
        override val enabled: () -> Boolean = { true },
        val action: (x: Int, y: Int) -> Boolean
    ) : WorldInputBinding

    /**
     * Picks a logical grid position before invoking the action.
     *
     * The position may lie outside the attached world.
     */
    class Grid(
        override val trigger: WorldInputTrigger,
        override val enabled: () -> Boolean = { true },
        val action: (x: Int, y: Int) -> Boolean
    ) : WorldInputBinding

    /**
     * Picks a placed object using the specified mode.
     */
    class Object(
        override val trigger: WorldInputTrigger,
        val mode: ObjectPickingMode = ObjectPickingMode.SPRITE_ALPHA,
        override val enabled: () -> Boolean = { true },
        val action: (PlacedObject) -> Boolean
    ) : WorldInputBinding

    /** Picks a movable world entity through its current sprite. */
    class Entity(
        override val trigger: WorldInputTrigger,
        val mode: EntityPickingMode = EntityPickingMode.SPRITE_ALPHA,
        override val enabled: () -> Boolean = { true },
        val action: (WorldEntity) -> Boolean
    ) : WorldInputBinding

    /**
     * Passes the screen position of the event without performing a pick.
     *
     * The position has its origin at the top left. Key triggers use the
     * current pointer position and also run while the pointer is over UI.
     */
    class Pointer(
        override val trigger: WorldInputTrigger,
        override val enabled: () -> Boolean = { true },
        val action: (screenX: Float, screenY: Float) -> Boolean
    ) : WorldInputBinding

    /**
     * Invokes an action without performing any picking.
     */
    class NoPicking(
        override val trigger: WorldInputTrigger,
        override val enabled: () -> Boolean = { true },
        val action: () -> Boolean
    ) : WorldInputBinding
}
