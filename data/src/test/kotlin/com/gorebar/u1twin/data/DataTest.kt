package com.gorebar.u1twin.data

import com.gorebar.u1twin.domain.model.CommandRejectedException
import com.gorebar.u1twin.domain.model.Docking
import com.gorebar.u1twin.domain.model.FileFilament
import com.gorebar.u1twin.domain.model.PrintResult
import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.model.LocalFile
import com.gorebar.u1twin.domain.model.PrinterCommand
import com.gorebar.u1twin.domain.model.PrinterLink
import com.gorebar.u1twin.domain.model.PrinterSource
import com.gorebar.u1twin.domain.motion.PathTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class DataTest {
    @get:Rule
    val cache = TemporaryFolder()

    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `status merges partial updates and removes the head offset`() {
        val status = PrinterStatus()
        // Trimmed from a real U1, firmware 2.2.0.
        status.merge(json("""{
            "print_stats": {"filename": "a.gcode", "state": "printing", "message": "", "info": {"total_layer": 200, "current_layer": 7}},
            "virtual_sdcard": {"file_position": 467730}, "display_status": {"progress": 0.07},
            "motion_report": {"live_position": [135.8, 147.9, 1.45, 463.6], "live_velocity": 54.0},
            "gcode_move": {"homing_origin": [0.1, -0.1, 0.05, 0.0], "speed_factor": 1.0},
            "extruder": {"temperature": 21.0, "target": 0.0, "state": "PARKED", "switch_count": 1269},
            "extruder3": {"temperature": 219.0, "target": 220.0, "state": "ACTIVATE", "switch_count": 1695},
            "print_task_config": {"filament_color_rgba": ["E72F1DFF", "000000FF", "6F4C2FFF", "FEE5A5FF"],
                "filament_type": ["PLA", "PLA", "PLA", "PETG"], "filament_exist": [true, true, true, true],
                "extruder_map_table": [3, 1, 2, 0]}}"""))
        assertEquals(.07f, status.toPrinter(0.0).progress, 0f)
        status.merge(json("""{"extruder3": {"temperature": 220.5}, "print_stats": {"message": null}}"""))
        val printer = status.toPrinter(12.5)

        assertEquals(PrintStatus.PRINTING, printer.status)
        assertEquals(135.7f, printer.position.x, 1e-3f)
        assertEquals(148f, printer.position.y, 1e-3f)
        assertEquals(3, printer.activeHead)
        assertEquals(3, printer.headFor(0))
        val head = printer.heads.last()
        assertEquals(220.5f, head.heater.temperature, 0f)
        assertEquals(220f, head.heater.target, 0f)
        assertEquals(Docking.ACTIVE, head.docking)
        assertEquals("PETG", head.filamentType)
        assertEquals(0xFFFEE5A5.toInt(), head.filamentColor)
        assertEquals(7, printer.currentLayer)
        assertEquals("", printer.message)
    }

    @Test
    fun `a finished print keeps the head map it was printed with`() {
        val status = PrinterStatus()
        status.merge(json("""{"print_stats": {"state": "complete"}, "print_task_config": {
            "extruder_map_table": [0, 1, 2, 3], "reprint_info": {"extruder_map_table": [3, 1, 2, 0]}}}"""))
        assertEquals(3, status.toPrinter(0.0).headFor(0))
        status.merge(json("""{"print_stats": {"state": "printing"}}"""))
        assertEquals(0, status.toPrinter(0.0).headFor(0))
    }

    @Test
    fun `an empty status gives a usable idle printer`() {
        val printer = PrinterStatus().toPrinter(0.0)
        assertEquals(PrintStatus.STANDBY, printer.status)
        assertEquals(-1, printer.activeHead)
        assertEquals(1f, printer.speedFactor, 0f)
    }

    @Test
    fun `demo print uses the four heads and its telemetry is trackable`() = runBlocking {
        val demo = DemoPrinter()
        val path = demo.toolpath
        assertEquals(240, path.layerCount)
        assertEquals(setOf(0, 1, 2, 3), path.toolChanges.map { it.tool }.toSet())
        assertTrue(path.bounds.minX > 40 && path.bounds.maxX < 230 && path.bounds.minY > 40 && path.bounds.maxY < 230)
        val printer = (demo.observe().first() as PrinterLink.Online).printer
        assertEquals(3, printer.objects.size)
        assertEquals(printer.objects.map { it.name }.toSet(), path.objectSpans.map { it.name }.toSet())
        // Telemetry never stops on a skipped piece.
        demo.obey(PrinterCommand.ExcludeObject(printer.currentObject))
        val after = (demo.observe().first() as PrinterLink.Online).printer
        assertTrue(after.excludedObjects.isNotEmpty() && after.currentObject !in after.excludedObjects)
        assertFalse(PathTracker(path).locate(printer.position.x, printer.position.y, printer.filePosition).isNaN())
    }

    @Test
    fun `screen and notification share one download until the file changes`() = runBlocking {
        val gcode = "M83\n;LAYER_CHANGE\n;Z:0.2\nG1 X10 Y10 E1\nG1 X20 Y10 E1\n".repeat(20_000)
        val downloads = AtomicInteger()
        var modified = "monday"
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val answer = MockResponse.Builder().addHeader("Last-Modified", modified)
                    if (request.method == "HEAD") return answer.addHeader("Content-Length", gcode.length).build()
                    downloads.incrementAndGet()
                    // Chunked, like the printer: no size here.
                    return answer.chunkedBody(gcode, 8192).build()
                }
            }
            server.start()
            val printers = PrinterRepositoryImpl(MoonrakerClient(cache.root), DemoPrinter())
            val source = PrinterSource.Network("127.0.0.1:${server.port}")
            val seen = Collections.synchronizedList(mutableListOf<Float>())
            val paths = List(2) { async(Dispatchers.Default) { printers.loadToolpath(source, "a b.gcode", seen::add) } }.awaitAll()
            assertSame(paths[0], paths[1])
            assertEquals(1, downloads.get())
            assertTrue(seen.any { it > 0f } && seen.all { it <= 1f })
            modified = "tuesday"
            assertNotSame(paths[0], printers.loadToolpath(source, "a b.gcode") {})
            assertEquals(2, downloads.get())
        }
    }

    @Test
    fun `a file is downloaded again after a restart only if it changed`() = runBlocking {
        var gcode = "M83\nG1 X10 Y10 E1\n"
        var modified = "Wed, 24 Dec 2025 10:39:20 GMT"
        val downloads = AtomicInteger()
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val answer = MockResponse.Builder().addHeader("Last-Modified", modified)
                    if (request.method == "HEAD") return answer.addHeader("Content-Length", gcode.length).build()
                    if (request.headers["If-Modified-Since"] == modified) return answer.code(304).build()
                    downloads.incrementAndGet()
                    return answer.chunkedBody(gcode, 8).build()
                }
            }
            server.start()
            // A new client each time, as when the app starts.
            suspend fun load() = MoonrakerClient(cache.root).run {
                loadToolpath(fileVersion("127.0.0.1:${server.port}", "a.gcode")) {}
            }
            val first = load()
            assertEquals(first.size, load().size)
            assertEquals(1, downloads.get())
            gcode += "G1 X20 E1\n"
            modified = "Thu, 25 Dec 2025 10:39:20 GMT"
            assertEquals(first.size + 1, load().size)
            assertEquals(2, downloads.get())
        }
    }

    @Test
    fun `starting a print sends the head map and python lists`() {
        val metadata = json(
            """{"filament_type": "PLA;;PE\"TG", "filament_weight": [10.5, 0, 3], "layer_height": 0.2,
            "filament_volume_type": ["standard"], "other": 1}""",
        )
        val rpc = PrinterCommand.Start("my vase.gcode", mapOf(0 to 3, 2 to 1)).toRpc(metadata)
        assertEquals("printer.gcode.script", rpc.method)
        assertEquals(
            "SDCARD_PRINT_FILE_WITH_PARAMETERS FILENAME=\"my vase.gcode\" MAP_TABLE=\"[[0, 3], [2, 1]]\" LAYER_HEIGHT=\"0.2\" " +
                "FILAMENT_TYPE=\"['PLA', 'NONE', 'PETG']\" FILAMENT_USED_G=\"[10.5, 0, 3]\" FILAMENT_VOLUME_TYPE=\"['standard']\"",
            rpc.params["script"].text(),
        )
    }

    @Test
    fun `names cannot smuggle commands and temperatures stay within limits`() {
        for (name in listOf("a\nM112", "a\" M112", "a;b", "a#b", "")) {
            assertThrows(CommandRejectedException::class.java) { PrinterCommand.ExcludeObject(name).toRpc() }
        }
        assertEquals("300", PrinterCommand.SetHeadTemperature(2, 900).toRpc().params["temp"].text())
        assertEquals("0", PrinterCommand.SetHeadTemperature(2, 200).toRpc().params["map"].text())
    }

    @Test
    fun `refusals are errors with a readable message`() {
        checkAccepted(json("""{"id": 1, "result": "ok"}"""))
        checkAccepted(json("""{"id": 1, "result": {"state": "success"}}"""))
        fun refusal(answer: String) = assertThrows(CommandRejectedException::class.java) { checkAccepted(json(answer)) }.message
        assertEquals("too hot", refusal("""{"result": {"state": "error", "message": "too hot"}}"""))
        assertEquals("SD busy", refusal("""{"error": {"message": "{\"coded\": \"1\", \"msg\":\"SD busy\", \"action\": \"none\"}"}}"""))
    }

    @Test
    fun `files and history are read as the printer sends them`() {
        val file = parseFile(
            json(
                """{"filename": "a.gcode", "modified": 10.5, "estimated_time": 6849, "filament_weight": [0.0, 86.17],
                "filament_colour": "#E2DEDB;#000000", "filament_type": "PLA;PETG", "thumbnails": [
                {"width": 48, "relative_path": ".thumbs/a-48.png"}, {"width": 300, "relative_path": ".thumbs/a-300.png"}]}""",
            ),
            "toys/",
        )
        assertEquals("toys/a.gcode", file.path)
        assertEquals("toys/.thumbs/a-300.png", file.thumbnail)
        assertEquals(listOf(FileFilament(1, 0xFF000000.toInt(), "PETG", 86.17f)), file.filaments)
        assertEquals(114, file.minutes)
        val print = parsePastPrint(
            json(
                """{"job_id": "1", "filename": "a.gcode", "status": "cancelled", "total_duration": 600, "exists": false,
                "filament_used": 500.0, "metadata": {"filament_total": 1000.0, "filament_weight_total": 30.0}}""",
            ),
        )
        assertEquals(PrintResult.CANCELLED, print.result)
        assertEquals(15f, print.grams, .01f)
        assertFalse(print.available)
    }

    @Test
    fun `a pause comes after the picked layer and can be read back`() {
        assertEquals("SET_PAUSE_AT_LAYER ENABLE=1 LAYER=13", PrinterCommand.PauseAfterLayer(12).toRpc().params["script"].text())
        assertEquals("SET_PAUSE_AT_LAYER ENABLE=0", PrinterCommand.PauseAfterLayer(null).toRpc().params["script"].text())
        val status = PrinterStatus()
        status.merge(
            json(
                """{"gcode_macro SET_PRINT_STATS_INFO": {"pause_at_layer": {"enable": true, "layer": 13, "call": "PAUSE"}},
                "led cavity_led": {"color_data": [[0.0, 0.0, 0.0, 1.0]]}}""",
            ),
        )
        assertEquals(12, status.toPrinter(0.0).pauseAfterLayer)
        assertEquals(true, status.toPrinter(0.0).light)
        status.merge(json("""{"gcode_macro SET_PRINT_STATS_INFO": {"pause_at_layer": {"enable": false, "layer": 13}}}"""))
        assertEquals(null, status.toPrinter(0.0).pauseAfterLayer)
    }

    @Test
    fun `printers are known by the name they announce`() {
        fun answer(vararg texts: String) = byteArrayOf(0, 1) + texts.flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() }
        assertEquals("Snapmaker U1", printerName(answer("_snapmaker", "device_name=Snapmaker U1", "sn=123")))
        assertEquals("Snapmaker", printerName(answer("_snapmaker", "sn=123")))
        assertEquals(null, printerName(answer("_http", "device_name=TV")))
    }

    @Test
    fun `only prints cut short tell where they stopped`() {
        fun print(status: String) = parsePastPrint(json("""{"status": "$status", "filament_used": 500.0, "metadata": {"modified": 10.5}}"""))
        assertEquals(500f, print("cancelled").stoppedAt)
        assertEquals(500f, print("klippy_shutdown").stoppedAt)
        assertEquals(null, print("completed").stoppedAt)
        assertEquals(10_500L, print("cancelled").fileModified)
    }

    @Test
    fun `an upload never replaces a file nor keeps odd characters`() = runBlocking {
        assertEquals("vase (3).gcode", freeName("vase.gcode", listOf("Vase.gcode", "vase (2).gcode")))
        assertEquals("a_b_M112.gcode", freeName("a;b\nM112.gcode", emptyList()))
        assertEquals("_x.gcode", freeName("../x.gcode", emptyList()))
        MockWebServer().use { server ->
            server.enqueue(MockResponse.Builder().body("""{"result": {"files": [{"filename": "vase.gcode"}], "dirs": []}}""").build())
            server.enqueue(MockResponse.Builder().code(201).body("{}").build())
            server.start()
            val progress = mutableListOf<Float>()
            val file = LocalFile("vase.gcode", 5) { "G1 X1".byteInputStream() }
            val path = PrinterRepositoryImpl(MoonrakerClient(cache.root), DemoPrinter())
                .upload(PrinterSource.Network("127.0.0.1:${server.port}"), file, progress::add)
            assertEquals("vase (2).gcode", path)
            assertEquals(1f, progress.last())
            server.takeRequest()
            val sent = server.takeRequest().body!!.utf8()
            assertTrue(sent.contains("filename=\"vase (2).gcode\"") && sent.contains("G1 X1"))
        }
    }
}
