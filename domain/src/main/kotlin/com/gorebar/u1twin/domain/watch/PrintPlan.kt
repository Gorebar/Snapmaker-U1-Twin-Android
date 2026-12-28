package com.gorebar.u1twin.domain.watch

import com.gorebar.u1twin.domain.gcode.Feature
import com.gorebar.u1twin.domain.gcode.MoveInfo
import com.gorebar.u1twin.domain.gcode.Toolpath

data class ToolSegment(val tool: Int, val length: Int)

/** What background tracking needs from a toolpath, small enough to outlive it. */
class PrintPlan(
    /** Slicer estimate at the start of each layer; empty if the file has none. */
    private val remainingByLayer: List<Int>,
    /** The progress bar, by colour. Lengths add up to 100. */
    val segments: List<ToolSegment>,
) {
    val tools: Set<Int> = segments.mapTo(mutableSetOf()) { it.tool }

    fun remainingMinutes(layer: Int): Int? = remainingByLayer.getOrNull((layer - 1).coerceAtLeast(0))

    companion object {
        private const val BUCKETS = 20

        fun from(path: Toolpath): PrintPlan {
            val total = path.remainingMinutesAt(0) ?: 0
            val byTool = Array(BUCKETS) { FloatArray(32) }
            for (point in 1 until path.size) {
                if (MoveInfo.feature(path.info[point]) == Feature.TRAVEL) continue
                val done = if (total > 0) {
                    1 - path.remainingMinutesAt(point)!! / total.toFloat()
                } else {
                    (path.distanceAt(point) / path.length).toFloat()
                }
                val bucket = (done * BUCKETS).toInt().coerceIn(0, BUCKETS - 1)
                byTool[bucket][MoveInfo.tool(path.info[point])] += (path.distanceAt(point) - path.distanceAt(point - 1)).toFloat()
            }
            val totals = FloatArray(32) { tool -> byTool.sumOf { it[tool].toDouble() }.toFloat() }
            var previous = 0
            val segments = mutableListOf<ToolSegment>()
            for (bucket in byTool) {
                // Relative to what each tool prints overall: a small red nose must show up next to a big body.
                val tool = bucket.indices.filter { bucket[it] > 0 }.maxByOrNull { bucket[it] / totals[it] } ?: previous
                val last = segments.lastOrNull()
                if (last?.tool == tool) segments[segments.lastIndex] = last.copy(length = last.length + 100 / BUCKETS)
                else segments += ToolSegment(tool, 100 / BUCKETS)
                previous = tool
            }
            return PrintPlan(
                remainingByLayer = (1..path.layerCount).mapNotNull { path.remainingMinutesAt(path.layerEnd(it - 1) + 1) },
                segments = segments,
            )
        }
    }
}
