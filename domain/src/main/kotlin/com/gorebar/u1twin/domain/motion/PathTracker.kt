package com.gorebar.u1twin.domain.motion

import com.gorebar.u1twin.domain.gcode.Toolpath
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Finds which point of the toolpath the nozzle is on. The printer reports where the nozzle is and
 * how far it has *read* the file; the read position runs ahead of the motion, so it is only an upper bound.
 */
class PathTracker(private val path: Toolpath) {
    private var lastPoint = -1
    private var lastDistance = 0.0
    private var lastX = 0f
    private var lastY = 0f
    private var misses = 0

    /** Distance along the path in mm, or NaN when the nozzle is off it (tool change, purge, homing). */
    fun locate(x: Float, y: Float, filePosition: Long): Double {
        val end = path.pointAtOffset(filePosition)
        val locked = lastPoint in 0..end
        val start = if (locked) (lastPoint - BACKTRACK).coerceAtLeast(1) else (end - LOOKBACK).coerceAtLeast(1)

        val straight = hypot(x - lastX, y - lastY)
        var bestScore = Double.MAX_VALUE
        var bestError = Float.MAX_VALUE
        var bestDistance = 0.0
        var bestPoint = -1
        for (i in start..end) {
            val x0 = path.x(i - 1)
            val y0 = path.y(i - 1)
            val dx = path.x(i) - x0
            val dy = path.y(i) - y0
            val squared = dx * dx + dy * dy
            val t = if (squared == 0f) 1f else (((x - x0) * dx + (y - y0) * dy) / squared).coerceIn(0f, 1f)
            val error = hypot(x0 + dx * t - x, y0 + dy * t - y)
            if (error > MAX_ERROR_MM) continue
            val from = path.distanceAt(i - 1)
            val distance = from + (path.distanceAt(i) - from) * t
            // Paths cross themselves and layers repeat: between equally close moves prefer the one that explains
            // the displacement with the least travel or, with no previous fix, the one nearest to the read position.
            val score = error + ADVANCE_WEIGHT *
                if (locked) abs(distance - lastDistance - straight) else path.distanceAt(end) - distance
            if (score < bestScore) {
                bestScore = score
                bestError = error
                bestDistance = distance
                bestPoint = i
            }
        }

        if (bestError > MAX_ERROR_MM) {
            if (++misses >= MISSES_TO_RELOCK) lastPoint = -1
            return Double.NaN
        }
        misses = 0
        lastPoint = bestPoint
        lastDistance = bestDistance
        lastX = x
        lastY = y
        return bestDistance
    }

    private companion object {
        const val MAX_ERROR_MM = 0.15f
        const val ADVANCE_WEIGHT = 0.002f
        const val BACKTRACK = 4
        const val LOOKBACK = 3000
        const val MISSES_TO_RELOCK = 12
    }
}
