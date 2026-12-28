package com.gorebar.u1twin.domain.model

import java.io.InputStream
import kotlin.math.sqrt

/** A G-code file stored in the printer. */
data class PrintFile(
    val path: String,
    /** Epoch milliseconds. */
    val modified: Long,
    val minutes: Int,
    val layers: Int,
    /** Path of its picture, for PrinterRepository.thumbnail. */
    val thumbnail: String?,
    /** Only the ones it really uses. */
    val filaments: List<FileFilament>,
) {
    val grams: Float get() = filaments.sumOf { it.grams.toDouble() }.toFloat()
}

/** What the slicer expected in one logical tool. The colour is opaque ARGB. */
data class FileFilament(val tool: Int, val color: Int, val type: String, val grams: Float)

enum class PrintResult { COMPLETED, CANCELLED, FAILED, RUNNING }

data class PastPrint(
    val id: String,
    val fileName: String,
    val result: PrintResult,
    /** Epoch milliseconds. */
    val startedAt: Long,
    val minutes: Int,
    val grams: Float,
    val thumbnail: String?,
    /** Whether the file is still in the printer. */
    val available: Boolean,
    /** Millimetres of filament used until it was cut short; null if it was not. */
    val stoppedAt: Float? = null,
    /** PrintFile.modified of what was printed: the same name can be sliced again. */
    val fileModified: Long = 0,
)

/** A file of the phone. [size] is -1 if unknown; [open] can be called again. */
class LocalFile(val name: String, val size: Long, val open: () -> InputStream)

/**
 * Physical head for each tool of a file: same material first, then the closest colour, and no head twice
 * unless there are more tools than heads.
 */
fun matchHeads(filaments: List<FileFilament>, heads: List<Toolhead>): Map<Int, Int> {
    if (heads.isEmpty()) return emptyMap()
    val matches = mutableMapOf<Int, Int>()
    val pairs = filaments.flatMap { filament -> heads.map { Triple(filament.tool, it.index, mismatch(filament, it)) } }
        .sortedBy { it.third }
    for ((tool, head) in pairs) if (tool !in matches && head !in matches.values) matches[tool] = head
    for ((tool, head) in pairs) if (tool !in matches) matches[tool] = head
    return matches
}

private fun mismatch(filament: FileFilament, head: Toolhead): Float =
    colorDistance(filament.color, head.filamentColor) +
        (if (head.hasFilament) 0f else 10_000f) +
        (if (sameMaterial(filament.type, head.filamentType)) 0f else 1_000f)

fun sameMaterial(a: String, b: String): Boolean = a.isEmpty() || b.isEmpty() || a.equals(b, ignoreCase = true)

/** 0 for the same colour, about 440 from black to white. */
fun colorDistance(a: Int, b: Int): Float {
    fun channel(shift: Int) = ((a shr shift and 255) - (b shr shift and 255)).toFloat()
    return sqrt(channel(16) * channel(16) + channel(8) * channel(8) + channel(0) * channel(0))
}
