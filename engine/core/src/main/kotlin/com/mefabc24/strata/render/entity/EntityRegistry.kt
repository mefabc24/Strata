package com.mefabc24.strata.render.entity

import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.mefabc24.strata.assets.StrataAssets
import com.mefabc24.strata.render.sprite.AlphaMask
import com.mefabc24.strata.render.sprite.alphaMaskFromClasspath
import com.mefabc24.strata.render.sprite.alphaMasksFromSpriteSheetClasspath
import com.mefabc24.strata.render.sprite.SpriteSettingsByState
import com.mefabc24.strata.render.sprite.SpriteSource
import com.mefabc24.strata.render.sprite.SpriteStateSettings
import com.mefabc24.strata.render.sprite.SpriteAlphaMaskCache
import com.mefabc24.strata.render.sprite.PreparedVisualDefinition
import com.mefabc24.strata.render.sprite.ResolvedVisual
import com.mefabc24.strata.render.sprite.SpriteDefinitionBuilder
import com.mefabc24.strata.render.sprite.VisualDefinition
import com.mefabc24.strata.render.sprite.VisualPlayback
import com.mefabc24.strata.render.sprite.VisualStateId
import com.mefabc24.strata.render.sprite.spriteSource
import com.mefabc24.strata.render.sprite.alphaMasksFromAtlasClasspath
import com.mefabc24.strata.world.Entity
import com.mefabc24.strata.world.WorldEntity
import kotlin.reflect.KClass
import com.mefabc24.strata.world.EntityDirection

/** Configures one entity type's bottom-center anchored sprite. */
class EntitySpriteSettings {
    /**
     * Controls this entity type's world rendering group.
     * Lower priorities render before higher priorities. The default is `0`.
     */
    var renderPriority: Int = 0

    /** Horizontal offset from the ground anchor in world units. */
    var offsetX: Float = 0f
    /** Vertical offset from the ground anchor in world units, upwards. */
    var offsetY: Float = 0f
    /** Width in world units before [scale], or null for the width of the image in pixels. */
    var width: Float? = null
    /** Height in world units before [scale], or null to keep the aspect ratio. */
    var height: Float? = null
    /** Factor applied to the resulting width and height. */
    var scale: Float = 1f
    /** Direction shown where no runtime entity exists, such as in spawn previews. */
    var representativeDirection: EntityDirection? = null

    internal fun validate() {
        require(offsetX.isFinite() && offsetY.isFinite()) {
            "Entity sprite offsets must be finite."
        }
        require(width == null || (width!!.isFinite() && width!! > 0f)) {
            "Entity sprite width must be finite and positive."
        }
        require(height == null || (height!!.isFinite() && height!! > 0f)) {
            "Entity sprite height must be finite and positive."
        }
        require(scale.isFinite() && scale > 0f) {
            "Entity sprite scale must be finite and positive."
        }
    }

    internal fun toStateDefaults() =
        SpriteStateSettings(offsetX, offsetY, width, height, scale)
}

/** One registered entity type and its prepared visual metadata. */
@Suppress("unused")
class EntityEntry internal constructor(
    val type: KClass<out Entity>,
    internal val definition: VisualDefinition<WorldEntity, EntitySpriteDefinition>,
    private val factory: (() -> Entity)?,
    internal val settings: EntitySpriteSettings,
    internal val spriteSettings: SpriteSettingsByState,
    private val representativeState: VisualStateId? = null
) {
    internal val sources = definition.sources().flatMap(EntitySpriteDefinition::sources)
    private var preparedDefinition:
        PreparedVisualDefinition<WorldEntity, PreparedEntitySprites>? = null
    private var preparedSprites: List<PreparedEntitySprites> = emptyList()

    val visual: EntityVisual
        get() {
            check(
                definition is VisualDefinition.Single &&
                    definition.source is EntitySpriteDefinition.Single
            ) {
                "Entity type $type requires a runtime entity for state or direction."
            }
            val prepared = preparedSprites.singleOrNull()
                as? PreparedEntitySprites.Single
            return prepared?.visual ?: error("Entity type $type is not prepared.")
        }

    /** Stable representative visual for menus and debug selection previews. */
    val selectionVisual: EntityVisual
        get() = representativeSprites().first.representativeVisual(
            settings.representativeDirection
        )

    private fun representativeSprites(): Pair<PreparedEntitySprites, VisualStateId?> {
        return when (val definition = definition) {
            is VisualDefinition.Single ->
                Pair(
                    preparedSprites.firstOrNull()
                        ?: error("Entity type $type is not prepared."),
                    null
                )

            is VisualDefinition.Stateful -> {
                val state = representativeState
                    ?: definition.states.keys.firstOrNull()
                    ?: error("Entity type $type has no visual states.")

                val index = definition.states.keys.indexOf(state)
                Pair(
                    preparedSprites.getOrNull(index)
                        ?: error("Entity type $type is not prepared."),
                    state
                )
            }
        }
    }

    internal fun resolveRepresentative(animationTime: Float): ResolvedEntityVisual {
        val (sprites, state) = representativeSprites()
        return ResolvedEntityVisual(
            visual = sprites.representativeVisual(settings.representativeDirection),
            stateTime = animationTime,
            state = state
        )
    }

    val isPrepared: Boolean
        get() = preparedDefinition != null

    /** Whether this entity can be created by engine tooling. */
    val isSpawnable: Boolean
        get() = factory != null

    /** Creates an entity through the explicitly registered factory. */
    fun create(): Entity {
        val create = factory
            ?: error("Entity type $type has no registered factory.")
        val entity = checkNotNull(create()) {
            "The entity factory for $type returned null."
        }
        check(type.isInstance(entity)) {
            "The factory for $type created ${entity::class}."
        }
        return entity
    }

    internal fun prepare(
        definition: PreparedVisualDefinition<WorldEntity, PreparedEntitySprites>,
        sprites: List<PreparedEntitySprites>
    ) {
        preparedDefinition = definition
        preparedSprites = sprites
    }

    internal fun resolve(
        entity: WorldEntity,
        animationTime: Float
    ): ResolvedVisual<PreparedEntitySprites> {
        return preparedDefinition?.resolve(entity, animationTime)
            ?: error("Entity type $type is not prepared.")
    }
}

/** The active entity visual and the clock used for its current frame. */
class ResolvedEntityVisual internal constructor(
    val visual: EntityVisual,
    val stateTime: Float,
    val state: VisualStateId?
) {
    val frame: EntityVisualFrame
        get() = visual.frameAt(stateTime)
}

/** Scene-owned visual registration for game entity types. */
@Suppress("unused")
class EntityRegistry internal constructor(
    directory: String,
    private val queueTexture: (String) -> Unit,
    private val regionFor: (String) -> TextureRegion,
    private val loadAlphaMask: (String) -> AlphaMask?,
    private val loadSpriteSheetAlphaMasks: (
        path: String,
        frameWidth: Int,
        frameHeight: Int,
        frameCount: Int?
    ) -> List<AlphaMask?> = ::alphaMasksFromSpriteSheetClasspath,
    private val queueAtlas: (String) -> Unit = {},
    private val atlasFor: (String) -> TextureAtlas = {
        error("Atlas resolver is not configured.")
    },
    private val loadAtlasAlphaMasks: (
        List<SpriteSource>
    ) -> Map<SpriteSource, List<AlphaMask?>> = ::alphaMasksFromAtlasClasspath
) {
    constructor(
        directory: String,
        assets: StrataAssets
    ) : this(
        directory = directory,
        queueTexture = assets::queueTexture,
        regionFor = assets::region,
        loadAlphaMask = ::alphaMaskFromClasspath,
        loadSpriteSheetAlphaMasks = ::alphaMasksFromSpriteSheetClasspath,
        queueAtlas = assets::queueAtlas,
        atlasFor = assets::atlas
    )

    private val baseDirectory = directory.trimEnd('/')
    private val registrations =
        linkedMapOf<KClass<out Entity>, EntityEntry>()
    private val alphaMaskCache = SpriteAlphaMaskCache(
        loadFile = loadAlphaMask,
        loadSheet = loadSpriteSheetAlphaMasks,
        sheetWidthFor = { path -> regionFor(path).regionWidth }
    )
    private var registrationOpen = true

    val entries: List<EntityEntry>
        get() = registrations.values.toList()

    /** A registration-order snapshot containing entries with factories. */
    val spawnableEntries: List<EntityEntry>
        get() = registrations.values.filter(EntityEntry::isSpawnable)

    fun <T : Entity> register(
        type: KClass<T>,
        sprite: String,
        factory: (() -> T)? = null,
        configure: EntitySpriteSettings.() -> Unit = {}
    ) {
        registerVisual(
            type = type,
            factory = factory,
            configure = configure
        ) { sprite(sprite) }
    }

    /**
     * Registers a static atlas region. The atlas path is used as supplied and
     * is not resolved relative to the entity directory.
     */
    fun <T : Entity> registerAtlas(
        type: KClass<T>,
        atlas: String,
        region: String,
        factory: (() -> T)? = null,
        configure: EntitySpriteSettings.() -> Unit = {}
    ) = registerVisual(
        type,
        factory,
        configure
    ) { atlas(atlas, region) }

    fun <T : Entity> registerAnimated(
        type: KClass<T>,
        frames: List<String>,
        frameDuration: Float,
        factory: (() -> T)? = null,
        configure: EntitySpriteSettings.() -> Unit = {}
    ) {
        registerVisual(
            type = type,
            factory = factory,
            configure = configure
        ) { animated(frames, frameDuration) }
    }

    /** Registers indexed atlas regions as a looping animation. */
    fun <T : Entity> registerAnimatedAtlas(
        type: KClass<T>,
        atlas: String,
        region: String,
        frameDuration: Float,
        factory: (() -> T)? = null,
        configure: EntitySpriteSettings.() -> Unit = {}
    ) = registerVisual(
        type,
        factory,
        configure
    ) { animatedAtlas(atlas, region, frameDuration) }

    fun <T : Entity> registerAnimated(
        type: KClass<T>,
        spriteSheet: String,
        frameWidth: Int,
        frameHeight: Int,
        frameDuration: Float,
        frameCount: Int? = null,
        factory: (() -> T)? = null,
        configure: EntitySpriteSettings.() -> Unit = {}
    ) {
        registerVisual(
            type = type,
            factory = factory,
            configure = configure
        ) {
            spriteSheet(
                spriteSheet,
                frameWidth,
                frameHeight,
                frameDuration,
                frameCount
            )
        }
    }

    inline fun <reified T : Entity> register(
        sprite: String,
        noinline factory: (() -> T)? = null,
        noinline configure: EntitySpriteSettings.() -> Unit = {}
    ) = register(T::class, sprite, factory, configure)

    inline fun <reified T : Entity> registerAtlas(
        atlas: String,
        region: String,
        noinline factory: (() -> T)? = null,
        noinline configure: EntitySpriteSettings.() -> Unit = {}
    ) = registerAtlas(T::class, atlas, region, factory, configure)

    inline fun <reified T : Entity> registerAnimated(
        frames: List<String>,
        frameDuration: Float,
        noinline factory: (() -> T)? = null,
        noinline configure: EntitySpriteSettings.() -> Unit = {}
    ) = registerAnimated(T::class, frames, frameDuration, factory, configure)

    inline fun <reified T : Entity> registerAnimatedAtlas(
        atlas: String,
        region: String,
        frameDuration: Float,
        noinline factory: (() -> T)? = null,
        noinline configure: EntitySpriteSettings.() -> Unit = {}
    ) = registerAnimatedAtlas(
        T::class,
        atlas,
        region,
        frameDuration,
        factory,
        configure
    )

    inline fun <reified T : Entity> registerAnimated(
        spriteSheet: String,
        frameWidth: Int,
        frameHeight: Int,
        frameDuration: Float,
        frameCount: Int? = null,
        noinline factory: (() -> T)? = null,
        noinline configure: EntitySpriteSettings.() -> Unit = {}
    ) = registerAnimated(
        T::class,
        spriteSheet,
        frameWidth,
        frameHeight,
        frameDuration,
        frameCount,
        factory,
        configure
    )

    /** Registers one sprite source through the shared sprite-definition DSL. */
    fun <T : Entity> registerVisual(
        type: KClass<T>,
        factory: (() -> T)? = null,
        configure: EntitySpriteSettings.() -> Unit = {},
        visual: SpriteDefinitionBuilder.() -> Unit
    ) {
        registerDefinition(
            type = type,
            definition = VisualDefinition.Single(
                EntitySpriteDefinition.Single(spriteSource(::resolvePath, visual))
            ),
            factory = factory,
            configure = configure
        )
    }

    inline fun <reified T : Entity> registerVisual(
        noinline factory: (() -> T)? = null,
        noinline configure: EntitySpriteSettings.() -> Unit = {},
        noinline visual: SpriteDefinitionBuilder.() -> Unit
    ) = registerVisual(T::class, factory, configure, visual)

    /** Registers visuals selected only by the entity's engine-owned direction. */
    fun <T : Entity> registerDirectional(
        type: KClass<T>,
        factory: (() -> T)? = null,
        configure: EntitySpriteSettings.() -> Unit = {},
        visual: EntitySpriteDefinitionBuilder.() -> Unit
    ) {
        registerDefinition(
            type,
            VisualDefinition.Single(
                EntitySpriteDefinitionBuilder(::resolvePath)
                    .apply(visual)
                    .buildEntity()
            ),
            factory,
            configure
        )
    }

    inline fun <reified T : Entity> registerDirectional(
        noinline factory: (() -> T)? = null,
        noinline configure: EntitySpriteSettings.() -> Unit = {},
        noinline visual: EntitySpriteDefinitionBuilder.() -> Unit
    ) = registerDirectional(T::class, factory, configure, visual)

    /**
     * Registers game-defined states for an entity type.
     *
     * All state assets are queued during setup. The resolver runs at runtime
     * and receives both the engine-owned entity and the typed game entity.
     * States use local playback by default, restarting when the state changes.
     * The settings in [configure] apply to every state that does not override
     * them.
     */
    fun <T : Entity> registerStateful(
        type: KClass<T>,
        stateFor: (WorldEntity) -> VisualStateId,
        factory: (() -> T)? = null,
        configure: EntitySpriteSettings.() -> Unit = {},
        states: EntityStatefulVisualBuilder.() -> Unit
    ) = registerStateful(
        type,
        { runtime, _ -> stateFor(runtime) },
        factory,
        configure,
        states
    )

    fun <T : Entity> registerStateful(
        type: KClass<T>,
        stateFor: (WorldEntity, T) -> VisualStateId,
        factory: (() -> T)? = null,
        configure: EntitySpriteSettings.() -> Unit = {},
        states: EntityStatefulVisualBuilder.() -> Unit
    ) {
        check(registrationOpen) {
            "Entity registry registration is already closed."
        }

        val built = EntityStatefulVisualBuilder(
            ::resolvePath,
            VisualPlayback.LOCAL
        ).apply(states).build()

        registerDefinition(
            type = type,
            definition = VisualDefinition.Stateful(
                states = built.states,
                stateFor = { runtime ->
                    stateFor(runtime, type.java.cast(runtime.entity))
                }
            ),
            factory = factory,
            configure = configure,
            representativeState = built.representativeState,
            stateSettings = built.settings
        )
    }

    inline fun <reified T : Entity> registerStateful(
        noinline stateFor: (WorldEntity) -> VisualStateId,
        noinline factory: (() -> T)? = null,
        noinline configure: EntitySpriteSettings.() -> Unit = {},
        noinline states: EntityStatefulVisualBuilder.() -> Unit
    ) = registerStateful(T::class, stateFor, factory, configure, states)

    inline fun <reified T : Entity> registerStateful(
        noinline stateFor: (WorldEntity, T) -> VisualStateId,
        noinline factory: (() -> T)? = null,
        noinline configure: EntitySpriteSettings.() -> Unit = {},
        noinline states: EntityStatefulVisualBuilder.() -> Unit
    ) = registerStateful(T::class, stateFor, factory, configure, states)

    internal fun prepare() {
        val preparedAtlasMasks = loadAtlasAlphaMasks(
            registrations.values.filterNot(EntityEntry::isPrepared)
                .flatMap(EntityEntry::sources)
                .filter {
                    it is SpriteSource.AtlasRegion ||
                        it is SpriteSource.AtlasAnimation
                }
        )
        registrations.values.forEach { entry ->
            if (entry.isPrepared) return@forEach

            val spritesBySource = entry.sources.associateWith { source ->
                val sprite = source.prepare(regionFor, atlasFor)
                val masks = alphaMaskCache.masksFor(source, preparedAtlasMasks)
                require(masks.size == sprite.frameCount) {
                    "Entity animation alpha-mask count must match its frame count."
                }
                sprite to masks
            }
            val preparedSprites = mutableListOf<PreparedEntitySprites>()
            val definition = entry.definition.prepareStates { state, entitySprites ->
                val settings = entry.spriteSettings[state]
                entitySprites.prepare { source ->
                    val (sprite, masks) = spritesBySource.getValue(source)
                    EntityVisual(
                        sprite = sprite,
                        alphaMasks = masks,
                        offsetX = settings.offsetX,
                        offsetY = settings.offsetY,
                        width = settings.width,
                        height = settings.height,
                        scale = settings.scale
                    )
                }.also(preparedSprites::add)
            }
            entry.prepare(definition, preparedSprites)
        }
    }

    internal fun freeze() {
        registrationOpen = false
    }

    fun get(entity: WorldEntity): EntityVisual? {
        return registrations[entity.entity::class]?.visual
    }

    /** Returns the registered world render priority for [entity]. */
    internal fun renderPriority(entity: WorldEntity): Int =
        registrations[entity.entity::class]?.settings?.renderPriority ?: 0

    /** Resolves the active state and animation clock for [entity]. */
    fun resolve(
        entity: WorldEntity,
        animationTime: Float
    ): ResolvedEntityVisual? {
        val resolved = registrations[entity.entity::class]
            ?.resolve(entity, animationTime)
            ?: return null
        return ResolvedEntityVisual(
            visual = resolved.visual.resolve(entity.direction),
            stateTime = resolved.stateTime,
            state = resolved.state
        )
    }

    /** Resolves the configured representative visual for [entity]. */
    internal fun resolveRepresentative(
        entity: WorldEntity,
        animationTime: Float
    ): ResolvedEntityVisual? = registrations[entity.entity::class]
        ?.resolveRepresentative(animationTime)

    private fun <T : Entity> registerDefinition(
        type: KClass<T>,
        definition: VisualDefinition<WorldEntity, EntitySpriteDefinition>,
        factory: (() -> T)?,
        configure: EntitySpriteSettings.() -> Unit,
        representativeState: VisualStateId? = null,
        stateSettings: Map<VisualStateId, SpriteStateSettings.() -> Unit> = emptyMap()
    ) {
        check(registrationOpen) {
            "Entity registry registration is already closed."
        }
        require(type !in registrations) {
            "Entity type $type is already registered."
        }

        val settings = EntitySpriteSettings().apply(configure)
        settings.validate()
        val spriteSettings = SpriteSettingsByState(
            defaults = settings.toStateDefaults(),
            overrides = stateSettings
        )
        val sources = definition.sources().flatMap(EntitySpriteDefinition::sources)
        sources.flatMap(SpriteSource::texturePaths).distinct().forEach(queueTexture)
        sources.flatMap(SpriteSource::atlasPaths).distinct().forEach(queueAtlas)
        registrations[type] = EntityEntry(
            type = type,
            definition = definition,
            factory = factory,
            settings = settings,
            spriteSettings = spriteSettings,
            representativeState = representativeState
        )
    }

    private fun resolvePath(path: String): String {
        return if (baseDirectory.isEmpty()) path else "$baseDirectory/$path"
    }

}
