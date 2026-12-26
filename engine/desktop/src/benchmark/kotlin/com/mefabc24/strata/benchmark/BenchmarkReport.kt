package com.mefabc24.strata.benchmark

import com.mefabc24.strata.render.RenderStats
import java.io.File
import java.util.Locale
import kotlin.math.ceil

/** Renderer counters copied from one frame, because [RenderStats] is reused. */
internal class FrameDetails(stats: RenderStats) {
    val staticPlanMs = stats.staticPlanMs
    val dynamicPlanMs = stats.dynamicPlanMs
    val objectsDrawn = stats.objectsDrawn
    val entitiesDrawn = stats.entitiesDrawn
    val drawCalls = stats.drawCalls
}

/** CPU time and allocations of one frame or one pick on the render thread. */
internal class Sample(
    val milliseconds: Double,
    val allocatedBytes: Long,
    val frame: FrameDetails? = null
)

/** Collects samples per scenario and summarizes them as a Markdown table. */
internal class BenchmarkReport {
    private data class SeriesKey(val scenario: String, val series: String)

    private val samples = linkedMapOf<SeriesKey, MutableList<Sample>>()
    private val collections = linkedMapOf<String, GarbageCollections>()

    fun add(scenario: String, series: String, sample: Sample) {
        samples.getOrPut(SeriesKey(scenario, series), ::mutableListOf) += sample
    }

    fun add(scenario: String, collected: GarbageCollections) {
        collections.merge(scenario, collected, GarbageCollections::plus)
    }

    fun summary(): String = buildString {
        appendLine(
            "| Scenario | Series | Samples | Median ms | P95 ms | P99 ms | Max ms | " +
                "Static plan ms | Dynamic plan ms | Allocated KB | " +
                "Objects / entities drawn | Draw calls | GCs (ms) |"
        )
        appendLine("|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|")
        samples.forEach { (key, series) ->
            val times = series.map(Sample::milliseconds)
            val frames = series.mapNotNull(Sample::frame)
            val collected = collections[key.scenario]
                ?.takeIf { key.series == FRAME_SERIES }
            appendLine(
                listOf(
                    key.scenario,
                    key.series,
                    series.size.toString(),
                    times.percentile(0.50).milliseconds(),
                    times.percentile(0.95).milliseconds(),
                    times.percentile(0.99).milliseconds(),
                    times.max().milliseconds(),
                    frames.medianOf { it.staticPlanMs },
                    frames.medianOf { it.dynamicPlanMs },
                    String.format(
                        Locale.ROOT,
                        "%.1f",
                        series.map { it.allocatedBytes / 1024.0 }.percentile(0.50)
                    ),
                    if (frames.isEmpty()) "-" else {
                        "${frames.map { it.objectsDrawn }.average().toInt()} / " +
                            "${frames.map { it.entitiesDrawn }.average().toInt()}"
                    },
                    if (frames.isEmpty()) "-" else {
                        frames.map { it.drawCalls }.average().toInt().toString()
                    },
                    collected?.let { "${it.count} (${it.milliseconds})" } ?: "-"
                ).joinToString(" | ", "| ", " |")
            )
        }
    }

    /** Writes every raw sample for later comparison. */
    fun writeCsv(file: File) {
        file.absoluteFile.parentFile.mkdirs()
        file.printWriter().use { out ->
            out.println(
                "scenario,series,ms,allocated_bytes,static_plan_ms,dynamic_plan_ms," +
                    "objects_drawn,entities_drawn,draw_calls"
            )
            samples.forEach { (key, series) ->
                series.forEach { sample ->
                    val frame = sample.frame
                    out.println(
                        listOf(
                            "\"${key.scenario}\"",
                            "\"${key.series}\"",
                            sample.milliseconds,
                            sample.allocatedBytes,
                            frame?.staticPlanMs ?: "",
                            frame?.dynamicPlanMs ?: "",
                            frame?.objectsDrawn ?: "",
                            frame?.entitiesDrawn ?: "",
                            frame?.drawCalls ?: ""
                        ).joinToString(",")
                    )
                }
            }
        }
    }

    private fun List<FrameDetails>.medianOf(value: (FrameDetails) -> Double): String =
        if (isEmpty()) "-" else map(value).percentile(0.50).milliseconds()

    private fun Double.milliseconds(): String = String.format(Locale.ROOT, "%.3f", this)

    /** Nearest-rank percentile. */
    private fun List<Double>.percentile(fraction: Double): Double {
        val rank = ceil(fraction * size).toInt().coerceIn(1, size)
        return sorted()[rank - 1]
    }

    companion object {
        const val FRAME_SERIES = "frame"
    }
}

/** Garbage collections observed while a scenario was measured. */
internal data class GarbageCollections(val count: Long, val milliseconds: Long) {
    operator fun plus(other: GarbageCollections) = GarbageCollections(
        count + other.count,
        milliseconds + other.milliseconds
    )

    operator fun minus(other: GarbageCollections) = GarbageCollections(
        count - other.count,
        milliseconds - other.milliseconds
    )
}
