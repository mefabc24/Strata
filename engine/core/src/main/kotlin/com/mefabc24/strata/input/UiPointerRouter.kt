package com.mefabc24.strata.input

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputMultiplexer
import com.badlogic.gdx.InputProcessor
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.EventListener
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Tooltip
import com.badlogic.gdx.scenes.scene2d.utils.ActorGestureListener
import com.badlogic.gdx.utils.Array as GdxArray

/** An input processor that keeps the pointer from the world everywhere. */
internal interface PointerBlocker : InputProcessor

/** A Scene2D listener that can turn its input blocking on and off. */
internal interface PointerBlockingListener : EventListener {
    val blocksPointer: Boolean
}

/**
 * Routes input through the UI layers and knows whether they keep the pointer
 * from the world.
 *
 * Events reach the world only if no UI handled them. Hovering has no such
 * event, so it is decided by the UI element below the pointer instead.
 */
internal class UiPointerRouter : InputMultiplexer() {
    private var pressedButtons = 0
    private var ownsPress = false

    /**
     * Whether the primary pointer currently belongs to the UI.
     *
     * A press that the UI handled keeps the pointer until its release, for
     * example while a slider is dragged beyond its panel.
     */
    fun ownsPointer(): Boolean {
        val input = Gdx.input
        if (ownsPress && input.isTouched) return true
        return blocksPointer(input.x, input.y)
    }

    override fun touchDown(
        screenX: Int,
        screenY: Int,
        pointer: Int,
        button: Int
    ): Boolean {
        val handled = super.touchDown(screenX, screenY, pointer, button)
        if (pointer == 0) {
            ownsPress = handled || (ownsPress && pressedButtons != 0)
            pressedButtons = pressedButtons or (1 shl button)
        }
        return handled
    }

    override fun touchUp(
        screenX: Int,
        screenY: Int,
        pointer: Int,
        button: Int
    ): Boolean {
        release(pointer, button)
        return super.touchUp(screenX, screenY, pointer, button)
    }

    override fun touchCancelled(
        screenX: Int,
        screenY: Int,
        pointer: Int,
        button: Int
    ): Boolean {
        release(pointer, button)
        return super.touchCancelled(screenX, screenY, pointer, button)
    }

    private fun release(pointer: Int, button: Int) {
        if (pointer != 0) return
        pressedButtons = pressedButtons and (1 shl button).inv()
        if (pressedButtons == 0) ownsPress = false
    }
}

private fun InputProcessor.blocksPointer(screenX: Int, screenY: Int): Boolean =
    when (this) {
        is PointerBlocker -> true
        is Stage -> hasBlockingActorAt(screenX, screenY)
        is InputMultiplexer -> {
            val processors = processors
            (0 until processors.size).any { index ->
                processors[index].blocksPointer(screenX, screenY)
            }
        }
        else -> false
    }

private val stagePosition = Vector2()

/**
 * Whether the actor at a screen position or one of its parents takes presses.
 *
 * The stage root is ignored. It covers the whole window and commonly has
 * listeners that only observe presses.
 */
private fun Stage.hasBlockingActorAt(screenX: Int, screenY: Int): Boolean {
    screenToStageCoordinates(
        stagePosition.set(screenX.toFloat(), screenY.toFloat())
    )
    var actor: Actor? = hit(stagePosition.x, stagePosition.y, true)
    while (actor != null && actor !== root) {
        if (actor.listeners.anyTakesPresses()) return true
        actor = actor.parent
    }
    return false
}

private fun GdxArray<EventListener>.anyTakesPresses(): Boolean =
    (0 until size).any { index -> this[index].takesPresses() }

/**
 * Listeners report whether they handle a press only while they process it, so
 * a listener with its own press handling counts as interactive.
 */
private fun EventListener.takesPresses(): Boolean = when (this) {
    is PointerBlockingListener -> blocksPointer
    is Tooltip<*> -> false
    is InputListener -> handlesTouchDown.get(javaClass)
    is ActorGestureListener -> true
    else -> false
}

/** Whether a listener class replaces the empty default of `touchDown`. */
private val handlesTouchDown = object : ClassValue<Boolean>() {
    override fun computeValue(type: Class<*>): Boolean =
        type.getMethod(
            "touchDown",
            InputEvent::class.java,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType
        ).declaringClass != InputListener::class.java
}
