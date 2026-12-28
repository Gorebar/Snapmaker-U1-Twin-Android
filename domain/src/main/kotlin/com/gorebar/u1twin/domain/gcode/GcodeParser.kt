package com.gorebar.u1twin.domain.gcode

import java.io.InputStream
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Streaming parser for Snapmaker Orca G-code. Works on bytes: files reach hundreds of MB and
 * a String per line would swamp the garbage collector. Single use.
 */
class GcodeParser {
    private var line = ByteArray(256)
    private var lineLength = 0

    private val xyz = FloatList()
    private val info = IntList()
    private val offsets = IntList()
    private val layers = IntList()
    private val layerFilament = FloatList()
    private val remainingPoint = IntList()
    private val remainingMinutes = IntList()
    private val toolChanges = mutableListOf<ToolChange>()
    private val objectSpans = mutableListOf<ObjectSpan>()
    private val objectNames = mutableMapOf<String, String>()
    private var objectName: String? = null
    private var objectStart = 0

    private var x = 0.0
    private var y = 0.0
    private var z = 0.0
    private var e = 0.0
    private var filament = 0.0
    private var feedrate = 0.0
    private var relativeMoves = false
    private var relativeExtrusion = false
    private var tool = 0
    private var printedTool = -1
    private var feature = Feature.OTHER
    private var width = 0.45f
    private var height = 0.2f

    private var minX = Float.MAX_VALUE
    private var minY = Float.MAX_VALUE
    private var maxX = -Float.MAX_VALUE
    private var maxY = -Float.MAX_VALUE
    private var maxZ = 0f

    /** Values of the current command, indexed by letter. NaN when absent. */
    private val params = DoubleArray(26)

    /** [onProgress] receives the bytes read so far; it may throw to abort. */
    fun parse(input: InputStream, onProgress: (Long) -> Unit = {}): Toolpath {
        addPoint(0, Feature.TRAVEL)
        val buffer = ByteArray(1 shl 16)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            for (i in 0 until read) {
                val byte = buffer[i]
                if (byte == NEW_LINE) {
                    // shortcut: offsets are Int, files over 2 GB would overflow; switch to LongArray if that ever happens.
                    processLine((total + i + 1).toInt())
                    lineLength = 0
                } else {
                    if (lineLength == line.size) line = line.copyOf(line.size * 2)
                    line[lineLength++] = byte
                }
            }
            total += read
            onProgress(total)
        }
        processLine(total.toInt())
        endObject()

        val empty = maxX < minX
        return Toolpath(
            xyz = xyz.release(),
            info = info.release(),
            fileOffset = offsets.release(),
            layerStart = layers.release(),
            remainingPoint = remainingPoint.release(),
            remainingMinutes = remainingMinutes.release(),
            toolChanges = toolChanges,
            bounds = if (empty) Bounds(85f, 85f, 185f, 185f, 50f) else Bounds(minX, minY, maxX, maxY, maxZ),
            objectSpans = objectSpans,
            layerFilament = layerFilament.release(),
        )
    }

    private fun processLine(endOffset: Int) {
        var start = 0
        while (start < lineLength && line[start] <= SPACE) start++
        if (start == lineLength) return
        when (line[start].toInt().toChar()) {
            ';' -> comment(start + 1)
            'G' -> {
                readParams(start)
                command(params[G].toIntOrMinusOne(), endOffset)
            }
            'M' -> {
                readParams(start)
                when (params['M' - 'A'].toIntOrMinusOne()) {
                    73 -> if (!params[R].isNaN()) {
                        remainingPoint.add(info.size)
                        remainingMinutes.add(params[R].toInt())
                    }
                    82 -> relativeExtrusion = false
                    83 -> relativeExtrusion = true
                }
            }
            'E' -> if (startsWith(start, OBJECT_START)) {
                endObject()
                val from = start + OBJECT_START.size
                val name = String(line, from, lineLength - from, Charsets.UTF_8).substringBefore(';').trim().uppercase()
                objectName = objectNames.getOrPut(name) { name }
                objectStart = info.size
            } else if (startsWith(start, OBJECT_END)) {
                endObject()
            }
            // Macros such as TIMELAPSE_TAKE_FRAME also start with T.
            'T' -> if (start + 1 < lineLength && line[start + 1] in DIGITS) {
                readParams(start)
                tool = params['T' - 'A'].toInt()
            }
        }
    }

    private fun endObject() {
        objectName?.let { if (info.size > objectStart) objectSpans += ObjectSpan(it, objectStart, info.size - 1) }
        objectName = null
    }

    private fun comment(start: Int) {
        when {
            startsWith(start, LAYER_CHANGE) -> {
                layers.add(info.size)
                layerFilament.add(filament.toFloat())
            }
            startsWith(start, TYPE) -> {
                val label = String(line, start + TYPE.size, lineLength - start - TYPE.size, Charsets.UTF_8).trim()
                feature = FEATURES[label] ?: Feature.OTHER
            }
            startsWith(start, WIDTH) -> readNumber(start + WIDTH.size).let { if (!it.isNaN()) width = it.toFloat() }
            startsWith(start, HEIGHT) -> readNumber(start + HEIGHT.size).let { if (!it.isNaN()) height = it.toFloat() }
        }
    }

    private fun command(code: Int, endOffset: Int) {
        when (code) {
            0, 1 -> move(endOffset)
            2, 3 -> arc(clockwise = code == 2, endOffset)
            90 -> relativeMoves = false
            91 -> relativeMoves = true
            92 -> {
                // Only E is reset by slicers; X/Y/Z would shift the origin, which the U1 profiles never do.
                if (!params[E].isNaN()) e = params[E]
            }
        }
    }

    private fun move(endOffset: Int) {
        val extruding = readExtrusion() > 0
        val toX = target(params[X], x)
        val toY = target(params[Y], y)
        val toZ = target(params[Z], z)
        if (toX == x && toY == y && toZ == z) return
        val planar = toX != x || toY != y
        x = toX
        y = toY
        z = toZ
        addPoint(endOffset, if (extruding && planar) feature else Feature.TRAVEL)
    }

    private fun arc(clockwise: Boolean, endOffset: Int) {
        if (params[I].isNaN() && params[J].isNaN()) return move(endOffset)
        val kind = if (readExtrusion() > 0) feature else Feature.TRAVEL
        val centerX = x + params[I].orZero()
        val centerY = y + params[J].orZero()
        val toX = target(params[X], x)
        val toY = target(params[Y], y)
        val toZ = target(params[Z], z)
        val fromZ = z
        val radius = hypot(x - centerX, y - centerY)
        val from = atan2(y - centerY, x - centerX)
        var sweep = atan2(toY - centerY, toX - centerX) - from
        if (clockwise && sweep >= -1e-9) sweep -= 2 * PI
        if (!clockwise && sweep <= 1e-9) sweep += 2 * PI
        val steps = ceil(kotlin.math.abs(sweep) * radius / ARC_STEP_MM).toInt().coerceIn(1, 360)
        for (step in 1..steps) {
            val t = step.toDouble() / steps
            x = if (step == steps) toX else centerX + radius * cos(from + sweep * t)
            y = if (step == steps) toY else centerY + radius * sin(from + sweep * t)
            z = fromZ + (toZ - fromZ) * t
            addPoint(endOffset, kind)
        }
    }

    private fun readExtrusion(): Double {
        if (!params[F].isNaN()) feedrate = params[F]
        val value = params[E]
        if (value.isNaN()) return 0.0
        val length = if (relativeExtrusion) value else (value - e).also { e = value }
        filament += length
        return length
    }

    private fun target(value: Double, current: Double) = when {
        value.isNaN() -> current
        relativeMoves -> current + value
        else -> value
    }

    private fun addPoint(endOffset: Int, kind: Feature) {
        val px = x.toFloat()
        val py = y.toFloat()
        val pz = z.toFloat()
        if (kind != Feature.TRAVEL) {
            if (tool != printedTool) {
                toolChanges += ToolChange(info.size, layers.size, tool)
                printedTool = tool
            }
            // The purge line and the tower would push the model off-centre.
            if (kind != Feature.OTHER && kind != Feature.PRIME_TOWER) {
                minX = minOf(minX, px)
                minY = minOf(minY, py)
                maxX = maxOf(maxX, px)
                maxY = maxOf(maxY, py)
                maxZ = maxOf(maxZ, pz)
            }
        }
        xyz.add(px)
        xyz.add(py)
        xyz.add(pz)
        info.add(MoveInfo.pack(tool, kind, width, height, (feedrate / 60).toFloat()))
        offsets.add(endOffset)
    }

    private fun readParams(start: Int) {
        params.fill(Double.NaN)
        var i = start
        while (i < lineLength) {
            val c = line[i].toInt().toChar()
            if (c == ';') return
            if (c in 'A'..'Z') params[c - 'A'] = readNumber(i + 1)
            i++
        }
    }

    private fun readNumber(start: Int): Double {
        var i = start
        val negative = i < lineLength && line[i] == MINUS
        if (negative) i++
        var mantissa = 0L
        var scale = 1.0
        var digits = 0
        var fraction = false
        while (i < lineLength) {
            val byte = line[i++]
            if (byte in DIGITS) {
                if (digits++ < 18) {
                    mantissa = mantissa * 10 + (byte - DIGITS.first)
                    if (fraction) scale *= 10.0
                }
            } else if (byte == DOT && !fraction) {
                fraction = true
            } else {
                break
            }
        }
        if (digits == 0) return Double.NaN
        return if (negative) -mantissa / scale else mantissa / scale
    }

    private fun startsWith(start: Int, prefix: ByteArray): Boolean {
        if (lineLength - start < prefix.size) return false
        for (i in prefix.indices) if (line[start + i] != prefix[i]) return false
        return true
    }

    private fun Double.toIntOrMinusOne() = if (isNaN()) -1 else toInt()
    private fun Double.orZero() = if (isNaN()) 0.0 else this

    private companion object {
        const val ARC_STEP_MM = 0.8
        const val NEW_LINE = '\n'.code.toByte()
        const val SPACE = ' '.code.toByte()
        const val MINUS = '-'.code.toByte()
        const val DOT = '.'.code.toByte()
        val DIGITS = '0'.code.toByte()..'9'.code.toByte()
        const val E = 'E' - 'A'
        const val F = 'F' - 'A'
        const val G = 'G' - 'A'
        const val I = 'I' - 'A'
        const val J = 'J' - 'A'
        const val R = 'R' - 'A'
        const val X = 'X' - 'A'
        const val Y = 'Y' - 'A'
        const val Z = 'Z' - 'A'
        val OBJECT_START = "EXCLUDE_OBJECT_START NAME=".toByteArray()
        val OBJECT_END = "EXCLUDE_OBJECT_END".toByteArray()
        val LAYER_CHANGE = "LAYER_CHANGE".toByteArray()
        val TYPE = "TYPE:".toByteArray()
        val WIDTH = "WIDTH:".toByteArray()
        val HEIGHT = "HEIGHT:".toByteArray()
        val FEATURES = Feature.entries.flatMap { f -> f.labels.map { it to f } }.toMap()
    }
}

private class IntList {
    private var data = IntArray(1024)
    var size = 0
        private set

    fun add(value: Int) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = value
    }

    /** Lets go of its own copy: both do not fit in the heap of a phone with millions of moves. */
    fun release() = data.copyOf(size).also { data = IntArray(0) }
}

private class FloatList {
    private var data = FloatArray(4096)
    private var size = 0

    fun add(value: Float) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = value
    }

    /** Lets go of its own copy: both do not fit in the heap of a phone with millions of moves. */
    fun release() = data.copyOf(size).also { data = FloatArray(0) }
}
