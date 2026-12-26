package com.mefabc24.strata.benchmark

import com.badlogic.gdx.graphics.OrthographicCamera
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What happens besides moving walkers and rendering frames. */
internal enum class Interaction {
    NONE,

    /** Places, relocates and removes one building near the camera. */
    CONSTRUCTION,

    /** Resolves sprite-accurate picks before and after each frame. */
    PICKING
}

/** Deterministic camera placement for a frame number. */
internal fun interface CameraPath {
    fun aim(camera: OrthographicCamera, mapSize: Int, frame: Int)
}

/** One measured combination of world contents, camera and interaction. */
internal data class Scenario(
    val name: String,
    val scene: SceneSpec,
    val camera: CameraPath = stillCamera(zoom = 1f),
    val interaction: Interaction = Interaction.NONE,
    val frames: Int = 200
)

internal val benchmarkScenarios: List<Scenario> = listOf(
    Scenario("128/600/200", SceneSpec(128, 600, 200)),
    Scenario("256/1200/0", SceneSpec(256, 1_200, 0)),
    Scenario("256/1200/1", SceneSpec(256, 1_200, 1)),
    Scenario("256/1200/300", SceneSpec(256, 1_200, 300)),
    Scenario("512/5000/0", SceneSpec(512, 5_000, 0)),
    Scenario("512/5000/1", SceneSpec(512, 5_000, 1)),
    Scenario("512/5000/300", SceneSpec(512, 5_000, 300), frames = 100),
    Scenario(
        name = "128/3000/300 dense, zoom 6",
        scene = SceneSpec(128, 3_000, 300),
        camera = stillCamera(zoom = 6f)
    ),
    Scenario(
        name = "256/1200/300 touring camera",
        scene = SceneSpec(256, 1_200, 300),
        camera = touringCamera()
    ),
    Scenario(
        name = "256/1200/1000",
        scene = SceneSpec(256, 1_200, 1_000),
        frames = 40
    ),
    Scenario(
        name = "512/5000/2000",
        scene = SceneSpec(512, 5_000, 2_000),
        frames = 10
    ),
    Scenario(
        name = "128/600/0 construction",
        scene = SceneSpec(128, 600, 0),
        interaction = Interaction.CONSTRUCTION,
        frames = 40
    ),
    Scenario(
        name = "256/1200/0 construction",
        scene = SceneSpec(256, 1_200, 0),
        interaction = Interaction.CONSTRUCTION,
        frames = 40
    ),
    Scenario(
        name = "256/1200/300 construction",
        scene = SceneSpec(256, 1_200, 300),
        interaction = Interaction.CONSTRUCTION,
        frames = 40
    ),
    Scenario(
        name = "512/5000/0 construction",
        scene = SceneSpec(512, 5_000, 0),
        interaction = Interaction.CONSTRUCTION,
        frames = 15
    ),
    Scenario(
        name = "256/1200/300 picking",
        scene = SceneSpec(256, 1_200, 300),
        interaction = Interaction.PICKING,
        frames = 60
    )
)

/** Looks at the center of the map. A zoom of one maps one unit to one pixel. */
private fun stillCamera(zoom: Float) = CameraPath { camera, mapSize, _ ->
    camera.showTile(mapSize / 2f, mapSize / 2f, zoom)
}

/** Circles across the map while repeatedly zooming between 0.5 and 3. */
private fun touringCamera() = CameraPath { camera, mapSize, frame ->
    val angle = 2f * PI.toFloat() * frame / FRAMES_PER_TOUR
    camera.showTile(
        tileX = mapSize * (0.5f + 0.35f * cos(angle)),
        tileY = mapSize * (0.5f + 0.35f * sin(angle)),
        zoom = 1.75f + 1.25f * sin(angle * ZOOM_CYCLES_PER_TOUR)
    )
}

private fun OrthographicCamera.showTile(tileX: Float, tileY: Float, zoom: Float) {
    position.set(
        (tileX - tileY) * BenchmarkSprites.TILE_WIDTH / 2f,
        -(tileX + tileY) * BenchmarkSprites.TILE_HEIGHT / 2f,
        0f
    )
    this.zoom = zoom
    update()
}

private const val FRAMES_PER_TOUR = 600f
private const val ZOOM_CYCLES_PER_TOUR = 5f
