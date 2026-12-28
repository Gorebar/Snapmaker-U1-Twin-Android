package com.gorebar.u1twin.domain

import com.gorebar.u1twin.domain.gcode.GcodeParser
import com.gorebar.u1twin.domain.gcode.Toolpath
import com.gorebar.u1twin.domain.model.Docking
import com.gorebar.u1twin.domain.model.Heater
import com.gorebar.u1twin.domain.model.LocalFile
import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.model.PrintStatus.CANCELLED
import com.gorebar.u1twin.domain.model.PrintStatus.COMPLETE
import com.gorebar.u1twin.domain.model.PrintStatus.ERROR
import com.gorebar.u1twin.domain.model.PrintStatus.PAUSED
import com.gorebar.u1twin.domain.model.PrintStatus.PRINTING
import com.gorebar.u1twin.domain.model.PrintStatus.STANDBY
import com.gorebar.u1twin.domain.model.Printer
import com.gorebar.u1twin.domain.model.PastPrint
import com.gorebar.u1twin.domain.model.PrintFile
import com.gorebar.u1twin.domain.model.PrinterCommand
import com.gorebar.u1twin.domain.model.PrinterLink
import com.gorebar.u1twin.domain.model.PrinterSource
import com.gorebar.u1twin.domain.model.Toolhead
import com.gorebar.u1twin.domain.model.Vec3
import com.gorebar.u1twin.domain.repository.PrinterRepository
import com.gorebar.u1twin.domain.usecase.ObservePrintUseCase
import com.gorebar.u1twin.domain.watch.PrintAlert
import com.gorebar.u1twin.domain.watch.PrintPlan
import com.gorebar.u1twin.domain.watch.PrintSnapshot
import com.gorebar.u1twin.domain.watch.ToolSegment
import com.gorebar.u1twin.domain.watch.alertBetween
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

class WatchTest {
    @get:Rule
    val timeout: Timeout = Timeout.seconds(10)

    // Two layers, 10 minutes: T0 prints both, T1 only a short stretch of the second.
    private val path = GcodeParser().parse(
        """
        M83
        M73 P0 R10
        ;LAYER_CHANGE
        G1 X100 E1
        ;LAYER_CHANGE
        M73 P50 R5
        G1 X0 E1
        M73 P90 R1
        T1
        G1 X10 E1
        """.trimIndent().byteInputStream(),
    )

    private fun printer(status: PrintStatus, layer: Int, loaded: Boolean = true) = Printer(
        eventTime = 0.0, status = status, message = "", fileName = "a.gcode", filePosition = 0, progress = .5f,
        currentLayer = layer, totalLayers = 2, totalDuration = 0f, position = Vec3(), velocity = 0f, speedFactor = 1f,
        heads = List(4) {
            Toolhead(it, Heater(), if (it == 3) Docking.ACTIVE else Docking.PARKED, 0, "PLA", it + 1, it != 3 || loaded)
        },
        bed = Heater(), toolMap = listOf(3, 1, 2, 0),
    )

    @Test
    fun `plan shows every colour where it matters and the time left per layer`() {
        val plan = PrintPlan.from(path)
        assertEquals(100, plan.segments.sumOf(ToolSegment::length))
        assertEquals(setOf(0, 1), plan.tools)
        assertEquals(1, plan.segments.last().tool)
        assertEquals(10, plan.remainingMinutes(1))
        assertNull(PrintPlan.from(GcodeParser().parse("".byteInputStream())).remainingMinutes(1))
    }

    @Test
    fun `alerts only when a running print changes`() {
        fun snap(status: PrintStatus, empty: Int = -1, online: Boolean = true) =
            PrintSnapshot(online = online, status = status, emptyHead = empty)
        assertEquals(PrintAlert.FINISHED, alertBetween(snap(PRINTING), snap(COMPLETE)))
        assertEquals(PrintAlert.FINISHED, alertBetween(snap(PRINTING, online = false), snap(COMPLETE)))
        assertEquals(PrintAlert.ERROR, alertBetween(snap(PAUSED), snap(ERROR)))
        assertEquals(PrintAlert.PAUSED, alertBetween(snap(PRINTING), snap(PAUSED)))
        assertEquals(PrintAlert.OUT_OF_FILAMENT, alertBetween(snap(PRINTING), snap(PAUSED, 2)))
        assertEquals(PrintAlert.OUT_OF_FILAMENT, alertBetween(snap(PAUSED), snap(PAUSED, 2)))
        assertNull(alertBetween(snap(PAUSED, 2), snap(PAUSED, 2)))
        assertNull(alertBetween(snap(PRINTING), snap(CANCELLED)))
        assertNull(alertBetween(snap(PRINTING), snap(PRINTING, online = false)))
        assertNull(alertBetween(snap(STANDBY), snap(COMPLETE)))
    }

    @Test
    fun `snapshots carry colours, a finish time and missing filament`() = runBlocking {
        var clock = 1_000L
        val repository = object : PrinterRepository {
            override fun observe(source: PrinterSource, motion: Boolean) = flow {
                assertFalse(motion)
                emit(PrinterLink.Online(printer(PRINTING, 1)))
                delay(300)
                clock = 2_000L
                emit(PrinterLink.Online(printer(PRINTING, 1)))
                emit(PrinterLink.Offline(""))
                delay(50)
                emit(PrinterLink.Online(printer(PAUSED, 1, loaded = false)))
            }

            override suspend fun loadToolpath(source: PrinterSource, fileName: String, onProgress: (Float) -> Unit): Toolpath = path
            override suspend fun filamentGrams(source: PrinterSource, fileName: String) = emptyList<Float>()
            override suspend fun check(source: PrinterSource) = Unit
            override suspend fun send(source: PrinterSource, command: PrinterCommand) = Unit
            override suspend fun files(source: PrinterSource) = emptyList<PrintFile>()
            override suspend fun history(source: PrinterSource) = emptyList<PastPrint>()
            override fun camera(source: PrinterSource) = error("Not used")
            override suspend fun upload(source: PrinterSource, file: LocalFile, onProgress: (Float) -> Unit) = error("Not used")
            override suspend fun thumbnail(source: PrinterSource, path: String) = ByteArray(0)
        }
        val all = ObservePrintUseCase(repository) { clock }(PrinterSource.Demo)
            .transformWhile { emit(it); it.status != PAUSED }
            .toList()

        val planned = all.first { it.finishAt != null }
        assertEquals(1_000L + 10 * 60_000, planned.finishAt)
        assertEquals("T0 is head 4", 4, planned.segments.first().color)
        assertTrue(planned.heads[3].active)
        val offline = all.first { !it.online }
        assertEquals("keeps the last known state", planned.copy(online = false), offline)
        assertEquals(3, all.last().emptyHead)
        assertNull(all.last().finishAt)
    }
}
