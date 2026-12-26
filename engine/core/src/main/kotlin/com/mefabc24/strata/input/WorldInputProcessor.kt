package com.mefabc24.strata.input

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputAdapter
import com.mefabc24.strata.iso.ObjectPickingMode
import com.mefabc24.strata.iso.EntityPickingMode
import com.mefabc24.strata.world.PlacedObject
import com.mefabc24.strata.world.TilePosition
import com.mefabc24.strata.world.WorldEntity

/**
 * Resolves input bindings and dispatches picked targets to the game.
 */
class WorldInputProcessor(
    private val bindings: List<WorldInputBinding>,
    private val pickTile: (Float, Float) -> TilePosition?,
    private val pickObject: (
        Float,
        Float,
        ObjectPickingMode
    ) -> PlacedObject?,
    private val pickEntity: (
        Float,
        Float,
        EntityPickingMode
    ) -> WorldEntity? = { _, _, _ -> null },
    private val pickGrid: (Float, Float) -> TilePosition = { x, y ->
        checkNotNull(pickTile(x, y)) {
            "Grid picking requires a logical grid picker."
        }
    }
) : InputAdapter() {

    private val pressedButtons = mutableMapOf<Int, MutableSet<Int>>()

    /**
     * Whether UI covers the world at the pointer.
     *
     * Pointer events never arrive here in that case. Key events do, but must
     * not pick the world behind the UI.
     */
    internal var pointerOverUi: () -> Boolean = { false }

    var enabled: Boolean = true
        set(value) {
            field = value

            if (!value) {
                pressedButtons.clear()
            }
        }

    override fun touchDown(
        screenX: Int,
        screenY: Int,
        pointer: Int,
        button: Int
    ): Boolean {
        if (!enabled) return false

        pressedButtons
            .getOrPut(pointer) { mutableSetOf() }
            .add(button)

        return dispatch(
            trigger = WorldInputTrigger.MouseDown(button),
            screenX = screenX.toFloat(),
            screenY = screenY.toFloat()
        )
    }

    override fun touchDragged(
        screenX: Int,
        screenY: Int,
        pointer: Int
    ): Boolean {
        if (!enabled) return false

        val buttons = pressedButtons[pointer] ?: return false

        for (button in buttons.toList()) {
            val handled = dispatch(
                trigger = WorldInputTrigger.MouseDrag(button),
                screenX = screenX.toFloat(),
                screenY = screenY.toFloat()
            )

            if (handled) return true
        }

        return false
    }

    override fun touchUp(
        screenX: Int,
        screenY: Int,
        pointer: Int,
        button: Int
    ): Boolean {
        val wasPressed = pressedButtons[pointer]?.remove(button) == true

        if (pressedButtons[pointer]?.isEmpty() == true) {
            pressedButtons.remove(pointer)
        }

        if (!enabled || !wasPressed) {
            return false
        }

        return dispatch(
            trigger = WorldInputTrigger.MouseUp(button),
            screenX = screenX.toFloat(),
            screenY = screenY.toFloat()
        )
    }

    override fun keyDown(keycode: Int): Boolean {
        return enabled && dispatch(
            trigger = WorldInputTrigger.KeyDown(keycode),
            screenX = Gdx.input.x.toFloat(),
            screenY = Gdx.input.y.toFloat(),
            worldCovered = pointerOverUi
        )
    }

    private fun dispatch(
        trigger: WorldInputTrigger,
        screenX: Float,
        screenY: Float,
        worldCovered: () -> Boolean = { false }
    ): Boolean {
        val pickingBlocked by lazy(LazyThreadSafetyMode.NONE, worldCovered)
        val pickedTile by lazy(LazyThreadSafetyMode.NONE) {
            pickTile(screenX, screenY)
        }
        val pickedGrid by lazy(LazyThreadSafetyMode.NONE) {
            pickGrid(screenX, screenY)
        }

        for (binding in bindings) {
            if (binding.trigger != trigger) continue
            if (!binding.enabled()) continue
            if (binding.picksWorld && pickingBlocked) continue

            val handled = when (binding) {
                is WorldInputBinding.Tile -> {
                    pickedTile?.let { tile ->
                        binding.action(tile.x, tile.y)
                    } ?: false
                }

                is WorldInputBinding.Grid -> {
                    binding.action(pickedGrid.x, pickedGrid.y)
                }

                is WorldInputBinding.Object -> {
                    val placed = pickObject(
                        screenX,
                        screenY,
                        binding.mode
                    )

                    placed != null && binding.action(placed)
                }

                is WorldInputBinding.Entity -> {
                    val entity = pickEntity(
                        screenX,
                        screenY,
                        binding.mode
                    )

                    entity != null && binding.action(entity)
                }

                is WorldInputBinding.Pointer -> {
                    binding.action(screenX, screenY)
                }

                is WorldInputBinding.NoPicking -> {
                    binding.action()
                }
            }

            if (handled) return true
        }

        return false
    }

    private val WorldInputBinding.picksWorld: Boolean
        get() = when (this) {
            is WorldInputBinding.Tile,
            is WorldInputBinding.Grid,
            is WorldInputBinding.Object,
            is WorldInputBinding.Entity -> true
            is WorldInputBinding.Pointer,
            is WorldInputBinding.NoPicking -> false
        }
}
