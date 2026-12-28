package com.gorebar.u1twin.domain.motion

import com.gorebar.u1twin.domain.gcode.Toolpath

/**
 * @property distance mm along the toolpath, NaN when the nozzle is off it.
 * @property read mm along the toolpath already read from the file, a little ahead of the nozzle.
 */
class MotionSample(
    val time: Double,
    val x: Float,
    val y: Float,
    val z: Float,
    val distance: Double,
    val head: Int,
    val read: Double = 0.0,
)

class NozzlePose {
    var x = 0f
    var y = 0f
    var z = 0f

    /** Physical head on the carriage, -1 if none. */
    var head = -1

    /** Move being printed and how much of it is done. */
    var point = 0
    var fraction = 0f
}

/**
 * Turns the 4 Hz telemetry into smooth motion: plays it back slightly late, so there is always a next
 * sample to move towards, and follows the real toolpath between samples instead of cutting corners.
 * Written by the network and read by the GL thread.
 */
class MotionTimeline {
    private val samples = ArrayDeque<MotionSample>()
    private var clockOffset = Double.NEGATIVE_INFINITY
    private var printed = 0.0
    private var located = false

    @Synchronized
    fun clear() {
        samples.clear()
        clockOffset = Double.NEGATIVE_INFINITY
        printed = 0.0
        located = false
    }

    /** [now] is any monotonic local clock in seconds, the same one passed to [read]. */
    @Synchronized
    fun push(sample: MotionSample, now: Double) {
        // The printer clock restarts with the printer.
        if (samples.isNotEmpty() && sample.time < samples.last().time) clear()
        // The largest offset seen belongs to the message with the least network delay.
        clockOffset = maxOf(clockOffset, sample.time - now)
        samples.addLast(sample)
        while (samples.size > MAX_SAMPLES) samples.removeFirst()
    }

    @Synchronized
    fun read(now: Double, path: Toolpath?, out: NozzlePose) {
        if (samples.isEmpty()) return
        val time = now + clockOffset - DELAY_SECONDS
        while (samples.size > 2 && samples[1].time <= time) samples.removeFirst()
        val a = samples[0]
        val b = samples.getOrElse(1) { a }
        val t = if (b.time > a.time) ((time - a.time) / (b.time - a.time)).coerceIn(0.0, 1.0).toFloat() else 1f

        out.head = if (t < 0.5f) a.head else b.head
        val onPath = path != null && !a.distance.isNaN() && !b.distance.isNaN() && b.distance >= a.distance
        if (!a.distance.isNaN()) {
            printed = a.distance
            located = true
        } else if (!located) {
            // Opened while paused or purging: the nozzle says nothing about the piece yet.
            printed = a.read
        }
        if (onPath) printed = a.distance + (b.distance - a.distance) * t

        if (path != null) {
            val previous = path.pointAtDistance(printed).coerceIn(0, path.size - 2)
            val from = path.distanceAt(previous)
            val span = path.distanceAt(previous + 1) - from
            out.point = previous + 1
            out.fraction = if (span > 0) ((printed - from) / span).toFloat().coerceIn(0f, 1f) else 1f
            if (onPath) {
                out.x = lerp(path.x(previous), path.x(previous + 1), out.fraction)
                out.y = lerp(path.y(previous), path.y(previous + 1), out.fraction)
                out.z = lerp(path.z(previous), path.z(previous + 1), out.fraction)
            }
        }
        if (!onPath) {
            out.x = lerp(a.x, b.x, t)
            out.y = lerp(a.y, b.y, t)
            out.z = lerp(a.z, b.z, t)
        }
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    private companion object {
        const val DELAY_SECONDS = 0.4
        const val MAX_SAMPLES = 40
    }
}
