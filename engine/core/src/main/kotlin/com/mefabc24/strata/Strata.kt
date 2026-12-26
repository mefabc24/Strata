package com.mefabc24.strata

import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.utils.Disposable
import com.mefabc24.strata.audio.SoundRegistry
import com.mefabc24.strata.audio.StrataAudio
import com.mefabc24.strata.input.StrataInput
import com.mefabc24.strata.iso.IsoWorldView
import com.mefabc24.strata.lighting.Lighting
import com.mefabc24.strata.placement.PlacementController
import com.mefabc24.strata.render.entity.EntityRegistry
import com.mefabc24.strata.render.`object`.ObjectRegistry
import com.mefabc24.strata.debug.DebugSettings
import com.mefabc24.strata.scene.StrataScene
import com.mefabc24.strata.simulation.SimulationController
import com.mefabc24.strata.terrain.TerrainId
import com.mefabc24.strata.terrain.TerrainRegistry
import com.mefabc24.strata.ui.StrataUi
import com.mefabc24.strata.ui.StrataUiTheme
import com.mefabc24.strata.world.Tile
import com.mefabc24.strata.world.World
import com.mefabc24.strata.event.EventBus
import com.mefabc24.strata.screen.ScreenManager
import com.mefabc24.strata.world.WorldManager

/**
 * Main facade for configuring and operating a Strata runtime.
 *
 * Strata owns one shared runtime with screen navigation and registered,
 * game-owned worlds.
 *
 * Except for [engineSettings] and [simulation], the runtime properties are
 * available only after [create], normally from [StrataGame.onReady] on. They
 * fail earlier, including inside the configuration block. [world], [view] and
 * [placement] address the active world and additionally require one.
 */
@Suppress("unused")
class Strata : Disposable {

    /** Process-wide engine settings. */
    val engineSettings = EngineSettings()

    /** Runtime control over simulation pause and time scaling. */
    val simulation = SimulationController()

    private var sceneSpec: SceneSpec? = null
    private var activeScene: StrataScene? = null

    private var configured = false
    private var disposed = false

    /** Active scene runtime. */
    val scene: StrataScene
        get() = activeScene
            ?: error("Strata has not been created yet.")

    /** Registered terrain types and their prepared visuals. */
    val terrain: TerrainRegistry
        get() = scene.terrain

    /** Registered object types and their prepared visuals. */
    val objects: ObjectRegistry
        get() = scene.objects

    /** Registered entity types and their prepared visuals. */
    val entities: EntityRegistry
        get() = scene.entities

    /** Registered sounds. */
    val sounds: SoundRegistry
        get() = scene.sounds

    /** Sound and music playback, and volumes. */
    val audio: StrataAudio
        get() = scene.audio

    /** Live settings of the developer diagnostics and tools. */
    val debug: DebugSettings
        get() = scene.debug

    /** Scene-owned synchronous event bus. */
    val events: EventBus
        get() = scene.events

    /** Runtime ambient and point lighting for the active scene. */
    val lighting: Lighting
        get() = scene.lighting

    /** The active world. Fails while no world is active, such as on a UI-only screen. */
    val world: World
        get() = scene.world

    /** Camera, projection and picking of the active world. Fails while no world is active. */
    val view: IsoWorldView
        get() = scene.view

    /**
     * Placement controller of the active world.
     *
     * Every world has its own controller. Fails while no world is active or if the
     * scene does not configure `placement {}`.
     */
    val placement: PlacementController
        get() = scene.placement

    /** Input routing between UI, developer tools and the world. */
    val input: StrataInput
        get() = scene.input

    /**
     * The single UI created with [createUi].
     *
     * UI defined on a screen is not available here. It belongs to [screens].
     */
    val ui: StrataUi
        get() = scene.ui

    /** Registered logical worlds and the currently displayed world. */
    val worlds: WorldManager
        get() = scene.worlds

    /** Registered screens, navigation history, and visible overlays. */
    val screens: ScreenManager
        get() = scene.screens

    /**
     * Configures this Strata runtime.
     *
     * Configuration is intentionally one-shot and must complete before
     * [create] is called.
     */
    fun configure(
        configure: StrataConfiguration.() -> Unit
    ): Strata {
        check(!configured) {
            "Strata has already been configured."
        }

        check(activeScene == null) {
            "Strata cannot be configured after creation."
        }

        check(!disposed) {
            "Strata has already been disposed."
        }

        val configuration =
            StrataConfiguration(
                engineSettings = engineSettings
            ).apply(configure)

        sceneSpec = checkNotNull(configuration.sceneSpec) {
            "Strata configuration must define a scene."
        }

        configured = true

        return this
    }

    /** Creates the configured scene runtime. */
    fun create() {
        check(!disposed) {
            "Strata has already been disposed."
        }

        check(configured) {
            "Strata must be configured before creation."
        }

        check(activeScene == null) {
            "Strata has already been created."
        }

        val spec = checkNotNull(sceneSpec)

        activeScene = StrataScene(
            terrainDirectory = spec.terrainDirectory,
            objectDirectory = spec.objectDirectory,
            entityDirectory = spec.entityDirectory,
            simulation = simulation,
            configure = spec.configure
        )
    }

    /**
     * Attaches game-owned world state to the active scene.
     *
     * Games with registered worlds or screens use [worlds] instead.
     */
    fun attachWorld(
        world: World,
        terrainFor: (Tile) -> TerrainId
    ) {
        scene.attachWorld(
            world = world,
            terrainFor = terrainFor
        )
    }

    /**
     * Creates and attaches one persistent UI outside of screen navigation.
     *
     * The caller owns [skin]. UI that belongs to a screen is defined with
     * `ui {}` in [screens] instead.
     */
    fun createUi(
        skin: Skin,
        theme: StrataUiTheme = StrataUiTheme(),
        configure: StrataUi.() -> Unit = {}
    ): StrataUi {
        return scene.createUi(
            skin = skin,
            theme = theme,
            configure = configure
        )
    }

    /**
     * Updates real-time and simulation systems and returns the simulation delta.
     */
    fun update(realDelta: Float): Float {
        val simulationDelta = simulation.simulationDelta(realDelta)
        scene.update(
            realDelta = realDelta,
            simulationDelta = simulationDelta
        )
        return simulationDelta
    }

    /** Registers screens through the navigation DSL after [create]. */
    fun screens(configure: ScreenManager.() -> Unit): ScreenManager {
        return screens.apply(configure)
    }

    /** Renders the active world and all visible UI. */
    fun render() {
        scene.render()
    }

    /** Applies a new window size to views and UI. */
    fun resize(
        width: Int,
        height: Int
    ) {
        activeScene?.resize(width, height)
    }

    override fun dispose() {
        if (disposed) return

        disposed = true

        try {
            activeScene?.dispose()
        } finally {
            activeScene = null
        }
    }
}

/**
 * One-shot configuration DSL for [Strata].
 */
class StrataConfiguration internal constructor(
    private val engineSettings: EngineSettings
) {

    internal var sceneSpec: SceneSpec? = null
        private set

    /** Configures process-wide engine settings. */
    fun engine(
        configure: EngineSettings.() -> Unit
    ) {
        engineSettings.apply(configure)
    }

    /**
     * Defines the scene owned by this Strata runtime.
     */
    fun scene(
        terrainDirectory: String,
        objectDirectory: String,
        entityDirectory: String = objectDirectory,
        configure: StrataScene.() -> Unit
    ) {
        check(sceneSpec == null) {
            "A Strata scene has already been configured."
        }

        sceneSpec = SceneSpec(
            terrainDirectory = terrainDirectory,
            objectDirectory = objectDirectory,
            entityDirectory = entityDirectory,
            configure = configure
        )
    }
}

internal data class SceneSpec(
    val terrainDirectory: String,
    val objectDirectory: String,
    val entityDirectory: String,
    val configure: StrataScene.() -> Unit
)
