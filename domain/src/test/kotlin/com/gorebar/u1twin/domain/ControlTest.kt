package com.gorebar.u1twin.domain

import com.gorebar.u1twin.domain.gcode.GcodeParser
import com.gorebar.u1twin.domain.gcode.ObjectSpan
import com.gorebar.u1twin.domain.model.Docking
import com.gorebar.u1twin.domain.model.FileFilament
import com.gorebar.u1twin.domain.model.Heater
import com.gorebar.u1twin.domain.model.PrintObject
import com.gorebar.u1twin.domain.model.Toolhead
import com.gorebar.u1twin.domain.model.Vec3
import com.gorebar.u1twin.domain.model.matchHeads
import com.gorebar.u1twin.domain.model.pickObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ControlTest {
    private fun square(name: String, x: Float, clockwise: Boolean = false): PrintObject {
        val corners = listOf(x to 0f, x + 10 to 0f, x + 10 to 10f, x to 10f)
        return PrintObject(name, (if (clockwise) corners.reversed() else corners).flatMap { listOf(it.first, it.second) })
    }

    @Test
    fun `a tap picks the nearest piece on its ray`() {
        val pieces = listOf(square("FAR", 30f), square("NEAR", 0f, clockwise = true))
        // Along X, 5 mm high: goes through both.
        assertEquals("NEAR", pickObject(pieces, Vec3(-50f, 5f, 5f), Vec3(1f, 0f, 0f), 20f)?.name)
        assertEquals("FAR", pickObject(pieces, Vec3(90f, 5f, 5f), Vec3(-1f, 0f, 0f), 20f)?.name)
        // Straight down.
        assertEquals("FAR", pickObject(pieces, Vec3(35f, 5f, 100f), Vec3(0f, 0f, -1f), 20f)?.name)
        // Between them, over them and away from them.
        assertNull(pickObject(pieces, Vec3(20f, 5f, 100f), Vec3(0f, 0f, -1f), 20f))
        assertNull(pickObject(pieces, Vec3(-50f, 5f, 25f), Vec3(1f, 0f, 0f), 20f))
        assertNull(pickObject(pieces, Vec3(-50f, 5f, 5f), Vec3(-1f, 0f, 0f), 20f))
    }

    @Test
    fun `the parser knows which moves belong to each piece`() {
        val path = GcodeParser().parse(
            """
            M83
            G1 X1
            EXCLUDE_OBJECT_START NAME=cube_1
            G1 X2 E1
            G1 X3 E1
            EXCLUDE_OBJECT_END NAME=cube_1
            G1 X4
            EXCLUDE_OBJECT_START NAME=Cube_2
            G1 X5 E1
            """.trimIndent().byteInputStream(),
        )
        assertEquals(listOf(ObjectSpan("CUBE_1", 2, 3), ObjectSpan("CUBE_2", 5, 5)), path.objectSpans)
    }

    @Test
    fun `filaments go to the head with the same material and closest colour`() {
        fun head(i: Int, color: Int, type: String = "PLA", loaded: Boolean = true) =
            Toolhead(i, Heater(), Docking.PARKED, 0, type, color, loaded)
        val heads = listOf(head(0, 0xE72F1D), head(1, 0x000000), head(2, 0x6F4C2F), head(3, 0xFEE5A5))
        val cream = FileFilament(0, 0xFFE0A0, "PLA", 1f)
        val black = FileFilament(1, 0x101010, "PLA", 1f)
        val red = FileFilament(3, 0xE72F1D, "PLA", 1f)
        assertEquals(mapOf(0 to 3, 1 to 1, 3 to 0), matchHeads(listOf(cream, black, red), heads))

        // The right colour in the wrong material, or in an empty head, does not count.
        val other = listOf(head(0, 0xFFE0A0, type = "PETG"), head(1, 0xFFE0A0, loaded = false), head(2, 0x0000FF))
        assertEquals(mapOf(0 to 2), matchHeads(listOf(cream), other))
        // More tools than heads: every tool still gets one.
        assertEquals(setOf(0, 1, 3), matchHeads(listOf(cream, black, red), heads.take(1)).keys)
    }
}
