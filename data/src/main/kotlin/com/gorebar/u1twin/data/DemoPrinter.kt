package com.gorebar.u1twin.data

import com.gorebar.u1twin.domain.gcode.GcodeParser
import com.gorebar.u1twin.domain.gcode.MoveInfo
import com.gorebar.u1twin.domain.gcode.Toolpath
import com.gorebar.u1twin.domain.model.Docking
import com.gorebar.u1twin.domain.model.Heater
import com.gorebar.u1twin.domain.model.FileFilament
import com.gorebar.u1twin.domain.model.PastPrint
import com.gorebar.u1twin.domain.model.PrintFile
import com.gorebar.u1twin.domain.model.PrintObject
import com.gorebar.u1twin.domain.model.PrintResult
import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.model.Printer
import com.gorebar.u1twin.domain.model.PrinterCommand
import com.gorebar.u1twin.domain.model.PrinterLink
import com.gorebar.u1twin.domain.model.Toolhead
import com.gorebar.u1twin.domain.model.Vec3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A virtual U1 that prints a vase, a tree and a bowl in four colours in a loop, through the same parser and tracker as a real one. */
internal class DemoPrinter {
    val toolpath: Toolpath by lazy { GcodeParser().parse(demoGcode().byteInputStream()) }

    /** What was asked for; shared by the screen and the notification, each with its own simulation. */
    private data class Orders(
        val status: PrintStatus = PrintStatus.PRINTING,
        val speed: Float = 1f,
        val fan: Float = 1f,
        val heads: Map<Int, Int> = emptyMap(),
        val bed: Int = 60,
        val excluded: Set<String> = emptySet(),
        val pauseAfter: Int? = null,
        /** Goes up with every new print. */
        val print: Int = 0,
    )

    private val orders = MutableStateFlow(Orders())

    fun obey(command: PrinterCommand) = orders.update {
        when (command) {
            PrinterCommand.Pause -> it.copy(status = PrintStatus.PAUSED)
            PrinterCommand.Resume -> it.copy(status = PrintStatus.PRINTING)
            PrinterCommand.Cancel -> it.copy(status = PrintStatus.CANCELLED)
            is PrinterCommand.SetSpeed -> it.copy(speed = command.percent / 100f)
            is PrinterCommand.SetFan -> it.copy(fan = command.percent / 100f)
            is PrinterCommand.SetHeadTemperature -> it.copy(heads = it.heads + (command.head to command.degrees))
            is PrinterCommand.SetBedTemperature -> it.copy(bed = command.degrees)
            is PrinterCommand.ExcludeObject -> it.copy(excluded = it.excluded + command.name)
            is PrinterCommand.PauseAfterLayer -> it.copy(pauseAfter = command.layer)
            is PrinterCommand.SetLight -> it
            is PrinterCommand.Start -> Orders(print = it.print + 1)
        }
    }

    fun files(): List<PrintFile> = listOf(
        PrintFile(
            path = DEMO_FILE,
            modified = System.currentTimeMillis() - DAY_MS,
            minutes = DEMO_MINUTES,
            layers = 240,
            thumbnail = null,
            filaments = DEMO_GRAMS.mapIndexed { tool, grams -> FileFilament(tool, COLORS[tool], "PLA", grams) },
        ),
    )

    fun history(): List<PastPrint> = listOf(PrintResult.COMPLETED, PrintResult.CANCELLED, PrintResult.COMPLETED)
        .mapIndexed { i, result ->
            val done = if (result == PrintResult.COMPLETED) 1f else .3f
            PastPrint(
                id = "$i",
                fileName = DEMO_FILE,
                result = result,
                startedAt = System.currentTimeMillis() - (i + 1) * DAY_MS,
                minutes = (DEMO_MINUTES * done).toInt(),
                grams = DEMO_GRAMS.sum() * done,
                thumbnail = null,
                available = true,
            )
        }

    fun observe(): Flow<PrinterLink> = flow<PrinterLink> {
        val path = toolpath
        val switches = IntArray(4) { 120 + it * 37 }
        val temperatures = FloatArray(4) { 160f }
        var time = 0.0
        var distance = path.length * .8
        var head = MoveInfo.tool(path.info[path.pointAtDistance(distance)])
        var x = 0f
        var y = 0f
        var status = PrintStatus.PRINTING
        var printed = orders.value.print

        suspend fun frame(active: Int, target: Int) {
            for (i in 0..3) {
                val goal = orders.value.heads[i]?.toFloat() ?: if (i == target) 220f else 160f
                temperatures[i] += (goal - temperatures[i]) * .12f
            }
            val order = orders.value
            val point = path.pointAtDistance(distance)
            val read = path.offsetAt(path.pointAtDistance(distance + 60)).toLong()
            emit(
                PrinterLink.Online(
                    Printer(
                        eventTime = time,
                        status = status,
                        message = "",
                        fileName = DEMO_FILE,
                        filePosition = read,
                        progress = (distance / path.length).toFloat(),
                        currentLayer = path.layerAt(point),
                        totalLayers = path.layerCount,
                        totalDuration = (distance / SPEED).toFloat(),
                        position = Vec3(x, y, path.z(point)),
                        velocity = SPEED,
                        speedFactor = order.speed,
                        fanSpeed = order.fan,
                        heads = List(4) {
                            Toolhead(
                                index = it,
                                heater = Heater(temperatures[it], order.heads[it]?.toFloat() ?: if (it == target) 220f else 160f),
                                docking = if (it == active) Docking.ACTIVE else Docking.PARKED,
                                switchCount = switches[it],
                                filamentType = "PLA",
                                filamentColor = COLORS[it],
                                hasFilament = true,
                            )
                        },
                        bed = Heater(order.bed.toFloat(), order.bed.toFloat()),
                        toolMap = listOf(0, 1, 2, 3),
                        objects = DEMO_OBJECTS,
                        excludedObjects = order.excluded,
                        pauseAfterLayer = order.pauseAfter,
                        currentObject = path.pieceAt(point + 1)?.name.orEmpty(),
                    ),
                ),
            )
            time += FRAME_SECONDS
            delay((FRAME_SECONDS * 1000).toLong())
        }

        suspend fun fly(toX: Float, toY: Float, active: Int, target: Int) {
            val step = FLY_SPEED * FRAME_SECONDS.toFloat()
            while (hypot(toX - x, toY - y) > step) {
                val scale = step / hypot(toX - x, toY - y)
                x += (toX - x) * scale
                y += (toY - y) * scale
                frame(active, target)
            }
            x = toX
            y = toY
            frame(active, target)
        }

        while (true) {
            val order = orders.value
            if (order.print != printed) {
                printed = order.print
                distance = 0.0
            }
            if (order.pauseAfter != null && path.layerAt(path.pointAtDistance(distance)) > order.pauseAfter) {
                orders.update { it.copy(status = PrintStatus.PAUSED, pauseAfter = null) }
                continue
            }
            if (order.status != PrintStatus.PRINTING) {
                status = order.status
                frame(if (status == PrintStatus.PAUSED) head else -1, -1)
                continue
            }
            status = PrintStatus.PRINTING
            val previous = path.pointAtDistance(distance).coerceAtMost(path.size - 2)
            val piece = path.pieceAt(previous + 1)
            if (piece != null && piece.name in order.excluded && piece.last < path.size - 1) {
                // Just past its last move, whatever the rounding.
                distance = maxOf(path.distanceAt(piece.last + 1), Math.nextUp(distance))
                continue
            }
            val span = path.distanceAt(previous + 1) - path.distanceAt(previous)
            val t = if (span > 0) ((distance - path.distanceAt(previous)) / span).toFloat() else 1f
            val toX = path.x(previous) + (path.x(previous + 1) - path.x(previous)) * t
            val toY = path.y(previous) + (path.y(previous + 1) - path.y(previous)) * t
            val tool = MoveInfo.tool(path.info[previous + 1])
            if (tool != head) {
                fly(DOCK_X + head * DOCK_PITCH, DOCK_Y, active = head, target = tool)
                fly(DOCK_X + tool * DOCK_PITCH, DOCK_Y, active = -1, target = tool)
                head = tool
                switches[tool]++
                fly(toX, toY, active = tool, target = tool)
            }
            x = toX
            y = toY
            frame(head, head)
            distance += SPEED * order.speed * FRAME_SECONDS
            if (distance >= path.length) {
                distance = path.length
                status = PrintStatus.COMPLETE
                repeat(FINISHED_FRAMES) { frame(-1, -1) }
                orders.update { it.copy(excluded = emptySet(), pauseAfter = null) }
                distance = 0.0
            }
        }
    }.flowOn(Dispatchers.Default)

    private fun Toolpath.pieceAt(point: Int) = objectSpans.firstOrNull { point in it.first..it.last }

    private companion object {
        const val DAY_MS = 86_400_000L
        const val FRAME_SECONDS = .25
        const val FINISHED_FRAMES = 40
        const val SPEED = 110f
        const val FLY_SPEED = 350f
        const val DOCK_X = 35f
        const val DOCK_Y = 332f
        const val DOCK_PITCH = 67.6f
        val COLORS = intArrayOf(0xFF7C4DFF.toInt(), 0xFFFF4081.toInt(), 0xFFFFB300.toInt(), 0xFF00E5C3.toInt())
    }
}

internal const val DEMO_FILE = "demo-trio.gcode"
internal const val DEMO_MINUTES = 88
internal val DEMO_GRAMS = listOf(9.4f, 10f, 6.4f, 14.4f)

private class Shape(val name: String, val x: Double, val y: Double, val layers: Int, val radius: (angle: Double, z: Double) -> Double)

private val SHAPES = listOf(
    // Twisted, with eight lobes.
    Shape("TWISTED_VASE", 92.0, 160.0, 240) { angle, z -> 27 + 7 * sin(z / 48 * PI * 1.35 + .4) + 3.2 * cos(8 * angle + z * .075) },
    // Three tiers, each one narrower.
    Shape("TREE", 180.0, 165.0, 220) { angle, z ->
        val tier = z / 44 * 3
        (32 - 8.5 * floor(tier)) * (1 - .62 * (tier % 1)) * (1 + .07 * cos(10 * angle)) * ((44 - z) / 5).coerceIn(0.0, 1.0)
    },
    Shape("BOWL", 138.0, 92.0, 90) { angle, z -> 20 + 13 * sqrt(z / 18) + (.4 + z * .09) * cos(12 * angle) },
)

internal val DEMO_OBJECTS = SHAPES.map { shape ->
    PrintObject(
        shape.name,
        (0 until 24).flatMap { step ->
            val angle = 2 * PI * step / 24
            val r = (1..shape.layers).maxOf { shape.radius(angle, it * .2) }
            listOf((shape.x + r * cos(angle)).toFloat(), (shape.y + r * sin(angle)).toFloat())
        },
    )
}

/** Solid bases and three walls. The vase has a colour per height band and a spiral stripe in the next one, which the others share. */
internal fun demoGcode(): String = buildString {
    val layers = SHAPES.maxOf { it.layers }
    val segments = 160
    val lineWidth = .42
    // String.format takes seconds for this many numbers on a phone. Only positive values here.
    fun number(value: Double): String {
        val hundredths = (value * 100).roundToInt()
        return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
    }

    append("M83\nT0\nG1 Z5 F9000\n")
    var tool = 0
    for (layer in 1..layers) {
        val z = layer * .2
        append(";LAYER_CHANGE\n;Z:${number(z)}\n;HEIGHT:0.2\nM73 P${layer * 100 / layers} R${(layers - layer) * DEMO_MINUTES / layers}\nG1 Z${number(z)} F9000\n")
        val band = (layer - 1) * 4 / layers
        val next = (band + 1) % 4
        // The stripes start above the solid base.
        val colors = SHAPES.filter { layer <= it.layers }.associateWith {
            when (it.name) {
                "TREE" -> 3 to next
                "BOWL" -> next to next
                else -> band to next
            }.let { (base, stripe) -> base to if (layer <= 5) base else stripe }
        }
        // The head in use goes first.
        for (color in colors.values.flatMap { it.toList() }.distinct().sortedByDescending { it == tool }) {
            if (color != tool) {
                append("T$color\n")
                tool = color
            }
            for ((shape, pair) in colors) {
                val (base, stripe) = pair
                if (color != base && color != stripe) continue
                append("EXCLUDE_OBJECT_START NAME=${shape.name}\n")
                for (ring in 0 until if (layer <= 5) 90 else 3) {
                    val feature = when {
                        ring == 0 -> "Outer wall"
                        ring < 3 -> "Inner wall"
                        else -> "Bottom surface"
                    }
                    append(";TYPE:$feature\n;WIDTH:$lineWidth\nG1 F${if (ring == 0) 3600 else 7200}\n")
                    var drawing = false
                    for (step in 0..segments) {
                        val angle = 2 * PI * step / segments
                        val r = shape.radius(angle, z) - ring * lineWidth
                        if (r <= .3) {
                            drawing = false
                            continue
                        }
                        val mine = color == if (sin(2 * angle - z * .11) > .72) stripe else base
                        val point = "X${number(shape.x + r * cos(angle))} Y${number(shape.y + r * sin(angle))}"
                        if (mine) append(if (drawing) "G1 $point E.05\n" else "G1 $point\n")
                        drawing = mine
                    }
                }
                append("EXCLUDE_OBJECT_END NAME=${shape.name}\n")
            }
        }
    }
}
