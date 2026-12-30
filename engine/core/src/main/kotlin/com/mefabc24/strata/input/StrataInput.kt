package com.mefabc24.strata.input

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputMultiplexer
import com.badlogic.gdx.InputProcessor

/**
 * Routes shortcuts, debug UI, game UI, debug tools, and game-world input in that
 * order.
 *
 * Games normally use only [addUiProcessor], [addShortcutProcessor], and the
 * functions that remove them. The others connect the layers owned by the engine.
 */
class StrataInput(
    worldProcessor: InputProcessor? = null
) {
    private val shortcutProcessors = mutableListOf<InputProcessor>()
    private val debugUiProcessors = mutableListOf<InputProcessor>()
    private val screenUiProcessors = mutableListOf<InputProcessor>()
    private val uiProcessors = mutableListOf<InputProcessor>()
    private var debugWorldProcessor: InputProcessor? = null
    private var worldProcessor: InputProcessor? = null
    private val uiRouter = UiPointerRouter()

    internal val processor: InputProcessor
        field = InputMultiplexer()

    init {
        if (worldProcessor != null) {
            setWorldProcessor(worldProcessor)
        }
    }

    /**
     * Adds a game-owned processor with priority over world input.
     *
     * It runs after the UI of visible screens and receives only events that
     * they did not consume. A processor other than a Scene2D stage suppresses
     * hovering only while it handles a press.
     *
     * The same processor cannot be registered more than once.
     */
    fun addUiProcessor(processor: InputProcessor) {
        check(uiProcessors.none { it === processor }) {
            "This UI input processor is already registered."
        }

        uiProcessors += processor
        rebuild()
    }

    /**
     * Removes a previously registered UI processor.
     *
     * Returns true when the processor was registered.
     */
    fun removeUiProcessor(processor: InputProcessor): Boolean {
        val index = uiProcessors.indexOfFirst {
            it === processor
        }

        if (index < 0) return false

        uiProcessors.removeAt(index)
        rebuild()
        return true
    }

    /**
     * Adds a game-owned processor that receives every event before any UI.
     *
     * It is meant for shortcuts of the whole application, such as one that
     * toggles the full screen. They would otherwise also reach the control that
     * has the keyboard focus. Handle nothing else, because the UI does not see it.
     */
    fun addShortcutProcessor(processor: InputProcessor) {
        check(shortcutProcessors.none { it === processor }) {
            "This shortcut input processor is already registered."
        }
        shortcutProcessors += processor
        rebuild()
    }

    /** Removes a previously registered shortcut processor. Returns whether it was registered. */
    fun removeShortcutProcessor(processor: InputProcessor): Boolean {
        val removed = shortcutProcessors.removeAll { it === processor }
        if (removed) rebuild()
        return removed
    }

    /**
     * Replaces the processors owned by the active screen stack.
     *
     * The list must already be ordered from the topmost screen down. It is
     * routed after the debug UI and before compatibility UI and world input.
     */
    internal fun setScreenUiProcessors(processors: List<InputProcessor>) {
        check(processors.indices.none { index ->
            processors.subList(0, index).any { it === processors[index] }
        }) {
            "A screen UI input processor was supplied more than once."
        }
        screenUiProcessors.clear()
        screenUiProcessors += processors
        rebuild()
    }

    /** Adds a debug UI processor at the highest input priority. */
    fun addDebugUiProcessor(processor: InputProcessor) {
        check(debugUiProcessors.none { it === processor }) {
            "This debug UI input processor is already registered."
        }
        debugUiProcessors += processor
        rebuild()
    }

    /** Removes a previously registered debug UI processor. */
    fun removeDebugUiProcessor(processor: InputProcessor): Boolean {
        val removed = debugUiProcessors.removeAll { it === processor }
        if (removed) rebuild()
        return removed
    }

    /** Installs the active debug world tool after UI and before game input. */
    fun setDebugWorldProcessor(processor: InputProcessor) {
        check(debugWorldProcessor == null) {
            "A debug world input processor is already registered."
        }
        debugWorldProcessor = processor
        rebuild()
    }

    fun removeDebugWorldProcessor(processor: InputProcessor): Boolean {
        if (debugWorldProcessor !== processor) return false
        debugWorldProcessor = null
        rebuild()
        return true
    }

    /**
     * Adds the single world processor after all registered UI processors.
     */
    fun setWorldProcessor(processor: InputProcessor) {
        check(worldProcessor == null) {
            "A world input processor is already registered."
        }

        worldProcessor = processor
        rebuild()
    }

    /**
     * Removes [processor] when it is the currently registered world input.
     */
    fun removeWorldProcessor(processor: InputProcessor): Boolean {
        if (worldProcessor !== processor) return false

        worldProcessor = null
        rebuild()
        return true
    }

    /** Replaces the active world processor during a world switch. */
    internal fun replaceWorldProcessor(processor: InputProcessor?) {
        worldProcessor = processor
        rebuild()
    }

    /**
     * Whether UI currently keeps the pointer from the world.
     *
     * This is the case over blocking panels and interactive controls, below a
     * blocking screen overlay, and while the UI owns a pressed button.
     */
    internal fun isPointerOverUi(): Boolean = uiRouter.ownsPointer()

    private fun rebuild() {
        uiRouter.clear()
        shortcutProcessors.forEach(uiRouter::addProcessor)
        debugUiProcessors.forEach(uiRouter::addProcessor)
        screenUiProcessors.forEach(uiRouter::addProcessor)
        uiProcessors.forEach(uiRouter::addProcessor)

        processor.clear()
        processor.addProcessor(uiRouter)
        debugWorldProcessor?.let(processor::addProcessor)
        worldProcessor?.let(processor::addProcessor)
    }

    /** Installs this router as libGDX's active input processor. */
    fun install() {
        Gdx.input.inputProcessor = processor
    }

    /**
     * Clears libGDX's input processor only when this router is still active.
     */
    fun uninstall() {
        if (Gdx.input.inputProcessor === processor) {
            Gdx.input.inputProcessor = null
        }
    }
}
