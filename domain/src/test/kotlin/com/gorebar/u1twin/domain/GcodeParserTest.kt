package com.gorebar.u1twin.domain

import com.gorebar.u1twin.domain.gcode.Feature
import com.gorebar.u1twin.domain.gcode.GcodeParser
import com.gorebar.u1twin.domain.gcode.MoveInfo
import com.gorebar.u1twin.domain.gcode.ToolChange
import com.gorebar.u1twin.domain.gcode.Toolpath
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GcodeParserTest {
    private fun parse(gcode: String): Toolpath = GcodeParser().parse(gcode.trimIndent().byteInputStream())
    private fun Toolpath.feature(point: Int) = MoveInfo.feature(info[point])

    @Test
    fun `reads moves, features, layers, tools and slicer times`() {
        val gcode = """
            M73 P0 R10
            M83
            G1 X10 Y10 Z.2 F6000
            ;LAYER_CHANGE
            ;TYPE:Outer wall
            ;WIDTH:0.42
            G1 X20 E.5 ; a comment X99
            TIMELAPSE_TAKE_FRAME
            T2
            M73 P50 R4
            ;LAYER_CHANGE
            G1 X20 Y-5.5 E0.7
            G1 E-1.5
            G1 X0
        """
        val path = parse(gcode)

        assertEquals(5, path.size)
        assertEquals(listOf(Feature.TRAVEL, Feature.OUTER_WALL, Feature.OUTER_WALL, Feature.TRAVEL), (1..4).map { path.feature(it) })
        assertEquals(20f, path.x(2), 0f)
        assertEquals(-5.5f, path.y(3), 0f)
        assertEquals(.2f, path.z(4), 0f)
        assertEquals(listOf(ToolChange(2, 1, 0), ToolChange(3, 2, 2)), path.toolChanges)
        assertEquals(listOf(0, 1, 2, 2), (1..4).map(path::layerAt))
        assertEquals(2, path.layerEnd(1))
        assertEquals(4, path.layerEnd(2))
        assertEquals(10, path.remainingMinutesAt(2))
        assertEquals(4, path.remainingMinutesAt(3))
        val offset = gcode.trimIndent().indexOf(" ; a comment").toLong()
        assertEquals(1, path.pointAtOffset(offset))
        assertEquals(2, path.pointAtOffset(offset + 20))
    }

    @Test
    fun `relative moves and absolute extrusion`() {
        val path = parse("M82\nG1 X5 E1\nG91\nG1 X5 E1\nG1 X-2 E2\nG90\nG92 E0\nG1 X1 E1")
        assertEquals(listOf(5f, 10f, 8f, 1f), (1..4).map(path::x))
        assertEquals(Feature.TRAVEL, path.feature(2))
        assertEquals(Feature.OTHER, path.feature(3))
        assertEquals(Feature.OTHER, path.feature(4))
    }

    @Test
    fun `arcs stay on the circle and end exactly`() {
        val path = parse("M83\nG1 X10 Y0\nG3 X0 Y10 I-10 J0 E1")
        for (i in 1 until path.size) assertEquals(10.0, kotlin.math.hypot(path.x(i), path.y(i)).toDouble(), 1e-3)
        assertEquals(0f, path.x(path.size - 1), 0f)
        assertEquals(10 + Math.PI * 5, path.length, .05)
    }

    @Test
    fun `empty file does not crash`() {
        val path = parse("")
        assertEquals(1, path.size)
        assertEquals(0, path.layerCount)
        assertEquals(0, path.layerAt(0))
        assertEquals(0, path.layerEnd(1))
        assertNull(path.remainingMinutesAt(0))
    }

    @Test
    fun `key points follow the print closely with far fewer moves`() {
        val circle = (1..400).joinToString("\n") { "G1 X%.3f Y%.3f E.01".format(Locale.ROOT, 20 * cos(it * PI / 200), 20 * sin(it * PI / 200)) }
        val path = parse("M83\nG1 X20 Y0\n;TYPE:Outer wall\n$circle\n;TYPE:Top surface\nG1 X30 E1\nG1 X25 E1\nG1 X25 Y5 E1\nG1 X0 Y0\nG1 X1 Y1")
        val keys = path.keyPoints
        assertEquals(0, keys.first())
        assertEquals(path.size - 1, keys.last())
        assertTrue("${keys.size} of ${path.size}", keys.size < path.size / 4)
        for ((from, to) in keys.toList().zipWithNext()) for (i in from + 1..to) {
            assertEquals(MoveInfo.seen(path.info[to]), MoveInfo.seen(path.info[i]))
            if (!MoveInfo.seen(path.info[to])) continue
            assertEquals(path.info[to], path.info[i])
            val dx = path.x(to) - path.x(from)
            val dy = path.y(to) - path.y(from)
            val t = (((path.x(i) - path.x(from)) * dx + (path.y(i) - path.y(from)) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
            assertTrue(hypot(path.x(i) - path.x(from) - t * dx, path.y(i) - path.y(from) - t * dy) <= Toolpath.DETAIL + 1e-4f)
        }
        assertEquals(1, path.keyAt(keys[2] - 1))
        assertEquals(2, path.keyAt(keys[2]))
    }

    @Test
    fun `filament used tells the layer, retractions included`() {
        val layer = ";LAYER_CHANGE\nG1 X10 E5\nG1 E-1\nG1 E1\nG1 X0 E5\n"
        val path = GcodeParser().parse(("M83\nG1 E3\n" + layer.repeat(3)).byteInputStream())
        assertEquals(listOf(1, 1, 2, 3, 3), listOf(0f, 12f, 13.5f, 24f, 999f).map(path::layerAtFilament))
    }
}
