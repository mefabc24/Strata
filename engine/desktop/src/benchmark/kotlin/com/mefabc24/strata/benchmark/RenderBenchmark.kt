package com.mefabc24.strata.benchmark

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.graphics.GL20
import com.mefabc24.strata.iso.EntityPickingMode
import com.mefabc24.strata.iso.IsoWorldView
import com.mefabc24.strata.iso.ObjectPickingMode
import com.sun.management.ThreadMXBean
import java.io.File
import java.lang.management.ManagementFactory
import kotlin.random.Random

/**
 * Measures the CPU cost of [IsoWorldView.render] for seeded scenes.
 *
 * Only public engine API is used, so the same sources measure any engine
 * version. Walker movement, camera placement and waiting for the GPU happen
 * outside the measured section. Results depend on the machine: compare only
 * runs from the same computer, JVM and settings.
 */
fun main(args: Array<String>) {
    val options = BenchmarkOptions.parse(args)
    val config = Lwjgl3ApplicationConfiguration().apply {
        setTitle("Strata render benchmark")
        setWindowedMode(VIEWPORT_WIDTH, VIEWPORT_HEIGHT)
        setInitialVisible(false)
        useVsync(false)
        setForegroundFPS(0)
        setIdleFPS(0)
    }
    Lwjgl3Application(RenderBenchmark(options), config)
}

private class BenchmarkOptions(
    val scenarios: List<Scenario>,
    val iterations: Int,
    val warmUpSeconds: Double,
    val csv: File?
) {
    companion object {
        fun parse(args: Array<String>): BenchmarkOptions {
            require(args.size % 2 == 0) { "Every option needs a value." }
            val values = args.toList().chunked(2).groupBy({ it[0] }, { it[1] })
            val unknown = values.keys - setOf(
                "--scenario", "--iterations", "--warmup-seconds", "--csv"
            )
            require(unknown.isEmpty()) { "Unknown options: $unknown" }

            val names = values["--scenario"]
            val scenarios = benchmarkScenarios.filter { scenario ->
                names == null || names.any { it in scenario.name }
            }
            require(scenarios.isNotEmpty()) {
                "No scenario matches $names. Available: ${benchmarkScenarios.map { it.name }}"
            }
            return BenchmarkOptions(
                scenarios = scenarios,
                iterations = values["--iterations"]?.last()?.toInt() ?: 3,
                warmUpSeconds = values["--warmup-seconds"]?.last()?.toDouble() ?: 4.0,
                csv = values["--csv"]?.last()?.let(::File)
            )
        }
    }
}

/** Runs the scenarios as one frame script; every yield presents a frame. */
private class RenderBenchmark(
    private val options: BenchmarkOptions
) : ApplicationAdapter() {
    private val report = BenchmarkReport()
    private val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
    private lateinit var game: BenchmarkGame
    private lateinit var script: Iterator<Unit>

    override fun create() {
        BenchmarkSprites.install()
        game = BenchmarkGame()
        game.create()
        println("Java: ${System.getProperty("java.vm.name")} ${System.getProperty("java.vm.version")}")
        println("JVM arguments: ${ManagementFactory.getRuntimeMXBean().inputArguments}")
        println("OpenGL: ${Gdx.gl.glGetString(GL20.GL_RENDERER)}")
        println("Viewport: ${Gdx.graphics.backBufferWidth}x${Gdx.graphics.backBufferHeight}")

        script = iterator {
            options.scenarios.forEach { scenario ->
                println("Running ${scenario.name}")
                warmUp(scenario)
                repeat(options.iterations) { measure(scenario) }
            }
        }
    }

    override fun render() {
        if (script.hasNext()) {
            script.next()
            return
        }
        println(report.summary())
        options.csv?.let(report::writeCsv)
        Gdx.app.exit()
    }

    override fun dispose() = game.dispose()

    /**
     * Runs a throw-away copy of the scenario until its code is compiled. The
     * measured copies start from the same seed, so both engine versions of a
     * comparison replay identical frames regardless of their warm-up length.
     */
    private suspend fun SequenceScope<Unit>.warmUp(scenario: Scenario) {
        val run = Run(scenario)
        val startedAt = System.nanoTime()
        do {
            step(run) { _, _ -> }
        } while (
            run.frame < minOf(scenario.frames, MIN_WARM_UP_FRAMES) ||
            System.nanoTime() - startedAt < options.warmUpSeconds * 1e9
        )
    }

    private suspend fun SequenceScope<Unit>.measure(scenario: Scenario) {
        val run = Run(scenario)
        System.gc()

        run.advance()
        report.add(scenario.name, "first frame", run.render())
        present()
        repeat(SETTLING_FRAMES) {
            run.advance()
            run.render()
            present()
        }

        val collectedBefore = garbageCollections()
        repeat(scenario.frames) {
            step(run) { series, sample ->
                report.add(scenario.name, series, sample)
            }
        }
        report.add(scenario.name, garbageCollections() - collectedBefore)
    }

    /** Advances one simulated frame including the scenario's interaction. */
    private suspend fun SequenceScope<Unit>.step(
        run: Run,
        record: (series: String, sample: Sample) -> Unit
    ) {
        when (run.scenario.interaction) {
            Interaction.NONE -> {
                run.advance()
                record(BenchmarkReport.FRAME_SERIES, run.render())
                present()
            }

            Interaction.CONSTRUCTION -> {
                val scene = run.scene
                val building = scene.place(scene.center, CONSTRUCTION_RADIUS)
                run.advance()
                record("place", run.render())
                present()

                scene.relocate(building, scene.center, CONSTRUCTION_RADIUS)
                run.advance()
                record("relocate", run.render())
                present()

                check(scene.world.remove(building))
                run.advance()
                record("remove", run.render())
                present()
            }

            Interaction.PICKING -> {
                val x = run.random.nextInt(VIEWPORT_WIDTH).toFloat()
                val y = run.random.nextInt(VIEWPORT_HEIGHT).toFloat()
                run.advance()
                record("pick object after movement", run.pickObject(x, y))
                record(BenchmarkReport.FRAME_SERIES, run.render())
                record("pick object after frame", run.pickObject(x, y))
                record("pick entity after frame", run.pickEntity(x, y))
                present()
            }
        }
    }

    /** Waits for the GPU outside the measurement and shows the frame. */
    private suspend fun SequenceScope<Unit>.present() {
        Gdx.gl.glFinish()
        yield(Unit)
    }

    private fun garbageCollections(): GarbageCollections =
        ManagementFactory.getGarbageCollectorMXBeans()
            .map { GarbageCollections(it.collectionCount, it.collectionTime) }
            .reduce(GarbageCollections::plus)

    /** One fresh world and view for a scenario. */
    private inner class Run(val scenario: Scenario) {
        val scene = BenchmarkScene(scenario.scene)
        val random = Random(scenario.scene.seed)
        private val view = game.show(scene)

        var frame = 0
            private set

        fun advance() {
            scene.keepWalkersMoving()
            game.update(FRAME_SECONDS)
            scenario.camera.aim(view.camera, scenario.scene.mapSize, frame)
            frame++
        }

        fun render(): Sample {
            Gdx.gl.glClearColor(0f, 0f, 0f, 1f)
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
            val sample = sample { view.render() }
            return Sample(
                sample.milliseconds,
                sample.allocatedBytes,
                FrameDetails(view.renderStats)
            )
        }

        fun pickObject(x: Float, y: Float) = sample {
            view.pickObject(x, y, ObjectPickingMode.SPRITE_ALPHA)
        }

        fun pickEntity(x: Float, y: Float) = sample {
            view.pickEntity(x, y, EntityPickingMode.SPRITE_ALPHA)
        }

        private inline fun sample(action: () -> Unit): Sample {
            val allocatedBefore = threads.currentThreadAllocatedBytes
            val startedAt = System.nanoTime()
            action()
            val elapsed = System.nanoTime() - startedAt
            val allocated = threads.currentThreadAllocatedBytes - allocatedBefore
            return Sample(elapsed / 1_000_000.0, allocated)
        }
    }

    private companion object {
        const val FRAME_SECONDS = 1f / 60f
        const val MIN_WARM_UP_FRAMES = 60
        const val SETTLING_FRAMES = 5
        const val CONSTRUCTION_RADIUS = 12
    }
}

private const val VIEWPORT_WIDTH = 1280
private const val VIEWPORT_HEIGHT = 720
