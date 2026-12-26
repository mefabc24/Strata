package com.mefabc24.strata.camera

import com.badlogic.gdx.Input

/**
 * Configures the input bindings used to control the camera.
 *
 * Keys and buttons use the constants of [Input.Keys] and [Input.Buttons].
 * Change a running camera through [CameraController.controls].
 */
class CameraControls {

    var moveUp: Int = Input.Keys.W
    var moveDown: Int = Input.Keys.S
    var moveLeft: Int = Input.Keys.A
    var moveRight: Int = Input.Keys.D

    var dragButton: Int = Input.Buttons.MIDDLE

    /**
     * Whether the movement keys move the camera.
     *
     * The keys are polled, so focused UI such as a text field does not stop them.
     */
    var keyboardMovementEnabled: Boolean = true
    var mouseDraggingEnabled: Boolean = true
    var zoomEnabled: Boolean = true

    internal fun copy(): CameraControls {
        return CameraControls().also { copy ->
            copy.moveUp = moveUp
            copy.moveDown = moveDown
            copy.moveLeft = moveLeft
            copy.moveRight = moveRight
            copy.dragButton = dragButton
            copy.keyboardMovementEnabled = keyboardMovementEnabled
            copy.mouseDraggingEnabled = mouseDraggingEnabled
            copy.zoomEnabled = zoomEnabled
        }
    }
}
