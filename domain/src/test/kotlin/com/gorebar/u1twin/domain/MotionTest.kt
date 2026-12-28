package com.gorebar.u1twin.domain

import com.gorebar.u1twin.domain.gcode.GcodeParser
import com.gorebar.u1twin.domain.motion.MotionSample
import com.gorebar.u1twin.domain.motion.MotionTimeline
import com.gorebar.u1twin.domain.motion.NozzlePose
import com.gorebar.u1twin.domain.motion.PathTracker
import com.gorebar.u1twin.domain.usecase.normalizeHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    // Out along Y=0 and back over the very same line, then up a corner.
    private val path = GcodeParser().parse("M83\nG1 X100 E1\nG1 X0 E1\nG1 Y50 E1\nG1 X50 E1".byteInputStream())

    @Test
    fun `tracker moves forward over overlapping moves and reports when it is off the path`() {
        val tracker = PathTracker(path)
        assertEquals(90.0, tracker.locate(90f, 0f, path.offsetAt(1).toLong()), .01)
        assertEquals(130.0, tracker.locate(70f, 0f, 999), .01)
        assertTrue(tracker.locate(90f, 30f, 999).isNaN())
        assertEquals(230.0, tracker.locate(0f, 30f, 999), .01)
    }

    @Test
    fun `short moves stay apart after kilometres of print`() {
        val laps = 5_000
        val gcode = "M83\n" + "G1 X200 Y200 E1\nG1 X0 Y0 E1\n".repeat(laps) + "G1 X.1 E1\nG1 X.2 E1\nG1 X.3 E1"
        val long = GcodeParser().parse(gcode.byteInputStream())
        val end = long.size - 1
        assertEquals(laps * 2 * kotlin.math.hypot(200.0, 200.0) + .3, long.length, .05)
        for (point in end - 2..end) assertEquals(.1, long.distanceAt(point) - long.distanceAt(point - 1), .02)
        assertEquals(end - 1, long.pointAtDistance(long.length - .05))
    }

    @Test
    fun `timeline goes round corners instead of cutting them`() {
        val timeline = MotionTimeline()
        val pose = NozzlePose()
        timeline.push(MotionSample(100.0, 0f, 40f, 0f, 240.0, 3), now = 5.0)
        timeline.push(MotionSample(100.25, 10f, 50f, 0f, 260.0, 3), now = 5.25)
        timeline.read(5.0 + .125 + .4, path, pose)
        assertEquals(0f, pose.x, .01f)
        assertEquals(50f, pose.y, .01f)
        assertEquals(3, pose.head)
    }

    @Test
    fun `printed progress freezes while the nozzle is off the path`() {
        val timeline = MotionTimeline()
        val pose = NozzlePose()
        timeline.push(MotionSample(1.0, 0f, 40f, 0f, 240.0, 0), now = 1.0)
        timeline.push(MotionSample(2.0, 0f, 300f, 0f, Double.NaN, -1), now = 2.0)
        timeline.read(1.5 + .4, path, pose)
        assertEquals(170f, pose.y, .5f)
        assertEquals(3, pose.point)
        assertEquals(.8f, pose.fraction, .01f)
    }

    @Test
    fun `a print opened while paused shows what was already read`() {
        val timeline = MotionTimeline()
        val pose = NozzlePose()
        timeline.push(MotionSample(1.0, 0f, 300f, 9f, Double.NaN, -1, read = 240.0), now = 1.0)
        timeline.read(2.0, path, pose)
        assertEquals(3, pose.point)
        assertEquals(.8f, pose.fraction, .01f)
        assertEquals("the nozzle stays where it is parked", 300f, pose.y, 0f)
    }

    @Test
    fun `hosts are normalized and anything else is rejected`() {
        assertEquals("192.168.1.5", normalizeHost(" http://192.168.1.5/ "))
        assertEquals("u1.local:7125", normalizeHost("u1.local:7125"))
        listOf("", "a b", "evil.com/path", "user@host", "host?x", "https://host").forEach { assertNull(it, normalizeHost(it)) }
    }
}
