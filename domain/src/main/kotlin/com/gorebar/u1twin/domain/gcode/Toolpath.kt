package com.gorebar.u1twin.domain.gcode

/** Slicer feature. The ordinal is stored in 4 bits and used by the shaders: 16 entries at most. */
enum class Feature(vararg val labels: String) {
    OTHER,
    OUTER_WALL("Outer wall"),
    INNER_WALL("Inner wall"),
    OVERHANG("Overhang wall"),
    SPARSE_INFILL("Sparse infill"),
    SOLID_INFILL("Internal solid infill"),
    TOP("Top surface", "Ironing"),
    BOTTOM("Bottom surface"),
    BRIDGE("Bridge", "Internal Bridge"),
    GAP_INFILL("Gap infill"),
    SUPPORT("Support", "Support transition"),
    SUPPORT_INTERFACE("Support interface"),
    PRIME_TOWER("Prime tower"),
    SKIRT("Skirt", "Brim"),
    TRAVEL,
}

/** Packed attributes of a move, read as is by the vertex shader. */
object MoveInfo {
    fun pack(tool: Int, feature: Feature, width: Float, height: Float, speed: Float): Int =
        tool.coerceIn(0, 31) or
            (feature.ordinal shl 5) or
            ((width * 100).toInt().coerceIn(0, 255) shl 9) or
            ((height * 100).toInt().coerceIn(0, 127) shl 17) or
            ((speed / 2).toInt().coerceIn(0, 255) shl 24)

    /** Same move without printing. */
    fun asTravel(info: Int): Int = info and (15 shl 5).inv() or (Feature.TRAVEL.ordinal shl 5)

    /** Whether it can be seen once the layers above cover it. */
    fun seen(info: Int): Boolean = when (feature(info)) {
        Feature.TRAVEL, Feature.INNER_WALL, Feature.SOLID_INFILL, Feature.GAP_INFILL -> false
        else -> true
    }

    fun tool(info: Int): Int = info and 31
    fun feature(info: Int): Feature = Feature.entries[(info shr 5) and 15]
}

data class ToolChange(val point: Int, val layer: Int, val tool: Int)

/** Moves [first]..[last] belong to the piece [name], in upper case like the printer reports it. */
data class ObjectSpan(val name: String, val first: Int, val last: Int)

data class Bounds(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float, val maxZ: Float)

/**
 * The whole print as a polyline in flat arrays. Move `i` goes from point `i - 1` to point `i`,
 * so its attributes live at index `i`.
 */
class Toolpath(
    val xyz: FloatArray,
    val info: IntArray,
    /** Byte offset of the end of the line that produced each point. */
    private val fileOffset: IntArray,
    /** First point of every layer. */
    private val layerStart: IntArray,
    private val remainingPoint: IntArray,
    private val remainingMinutes: IntArray,
    val toolChanges: List<ToolChange>,
    val bounds: Bounds,
    /** In file order. */
    val objectSpans: List<ObjectSpan> = emptyList(),
    /** Filament used before each layer, in mm. */
    private val layerFilament: FloatArray = FloatArray(0),
) {
    val size: Int = info.size
    val layerCount: Int get() = layerStart.size

    /** Travelled distance up to the first point of each block, in mm. */
    private val blockDistance = DoubleArray(size / BLOCK + 1)

    /**
     * Travelled distance from the start of its block up to each point. A big print travels kilometres, too much
     * for one Float to tell its moves apart, and Doubles would take more memory.
     */
    private val distanceInBlock = FloatArray(size).also { d ->
        var total = 0.0
        for (i in 1 until size) {
            val dx = (xyz[i * 3] - xyz[i * 3 - 3]).toDouble()
            val dy = (xyz[i * 3 + 1] - xyz[i * 3 - 2]).toDouble()
            val dz = (xyz[i * 3 + 2] - xyz[i * 3 - 1]).toDouble()
            total += kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
            if (i % BLOCK == 0) blockDistance[i / BLOCK] = total
            d[i] = (total - blockDistance[i / BLOCK]).toFloat()
        }
    }
    val length: Double get() = distanceAt(size - 1)

    /**
     * Points enough to draw a finished layer from outside within [DETAIL] mm: what its walls hide is left out,
     * and slicers cut curves in moves thinner than a pixel. The move ending in each of them stands for the ones
     * skipped before it, all with the same attributes or all unseen.
     */
    val keyPoints: IntArray = IntArray(size).let { keys ->
        var count = 0
        var anchor = 0
        for (i in 0 until size) {
            if (i > anchor + 1 && !joins(anchor, i)) {
                anchor = i - 1
                keys[count++] = anchor
            }
            if (i == 0 || i == size - 1) keys[count++] = i
        }
        keys.copyOf(count)
    }

    /** Whether one straight move from [first] to [last] can replace those in between. */
    private fun joins(first: Int, last: Int): Boolean {
        if (last - first > LONGEST_JOIN) return false
        if (!MoveInfo.seen(info[last])) return !MoveInfo.seen(info[last - 1])
        if (info[last] != info[last - 1]) return false
        val dx = x(last) - x(first)
        val dy = y(last) - y(first)
        val dz = z(last) - z(first)
        val square = dx * dx + dy * dy + dz * dz
        for (i in first + 1 until last) {
            val px = x(i) - x(first)
            val py = y(i) - y(first)
            val pz = z(i) - z(first)
            val t = if (square == 0f) 0f else ((px * dx + py * dy + pz * dz) / square).coerceIn(0f, 1f)
            val ex = px - t * dx
            val ey = py - t * dy
            val ez = pz - t * dz
            if (ex * ex + ey * ey + ez * ez > DETAIL * DETAIL) return false
        }
        return true
    }

    /** Position in [keyPoints] of the last one not beyond [point]. */
    fun keyAt(point: Int): Int = floorIndex(keyPoints.size) { keyPoints[it] <= point }

    /** Printed features present in the file, in order of declaration. */
    fun features(): List<Feature> {
        var mask = 0
        for (i in 1 until size) mask = mask or (1 shl MoveInfo.feature(info[i]).ordinal)
        return Feature.entries.filter { it != Feature.TRAVEL && mask and (1 shl it.ordinal) != 0 }
    }

    fun x(point: Int) = xyz[point * 3]
    fun y(point: Int) = xyz[point * 3 + 1]
    fun z(point: Int) = xyz[point * 3 + 2]
    fun distanceAt(point: Int): Double = blockDistance[point / BLOCK] + distanceInBlock[point]
    fun offsetAt(point: Int) = fileOffset[point]

    /** Last point already read by the printer at a file position. */
    fun pointAtOffset(offset: Long): Int = floorIndex(size) { fileOffset[it] <= offset }

    /** Last point reached after travelling [mm]. */
    fun pointAtDistance(mm: Double): Int = floorIndex(size) { distanceAt(it) <= mm }

    /** 1-based layer, or 0 before the first one. */
    fun layerAt(point: Int): Int = floorIndex(layerCount) { layerStart[it] <= point } + 1

    /** 1-based layer being printed after using that much filament. */
    fun layerAtFilament(mm: Float): Int = (floorIndex(layerFilament.size) { layerFilament[it] <= mm } + 1).coerceAtLeast(1)

    /** Last point of a 1-based layer. */
    fun layerEnd(layer: Int): Int = if (layer >= layerCount) size - 1 else (layerStart[layer] - 1).coerceAtLeast(0)

    /** Slicer estimate (M73), or null if the file has none. */
    fun remainingMinutesAt(point: Int): Int? {
        val i = floorIndex(remainingPoint.size) { remainingPoint[it] <= point }
        return remainingMinutes.getOrNull(i.coerceAtLeast(0))
    }

    private inline fun floorIndex(count: Int, matches: (Int) -> Boolean): Int {
        var low = 0
        var high = count - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (matches(mid)) low = mid + 1 else high = mid - 1
        }
        return high
    }

    companion object {
        const val DETAIL = .1f
        private const val LONGEST_JOIN = 32
        private const val BLOCK = 1024
    }
}
