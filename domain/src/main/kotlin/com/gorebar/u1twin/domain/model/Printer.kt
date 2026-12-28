package com.gorebar.u1twin.domain.model

/** Where the live data comes from. */
sealed interface PrinterSource {
    data object Demo : PrinterSource
    data class Network(val host: String) : PrinterSource
}

/** A printer announced in the local network. */
data class FoundPrinter(val name: String, val host: String)

sealed interface PrinterLink {
    data object Connecting : PrinterLink
    data class Online(val printer: Printer) : PrinterLink
    data class Offline(val reason: String) : PrinterLink
}

enum class PrintStatus { STANDBY, PRINTING, PAUSED, COMPLETE, CANCELLED, ERROR }

enum class Docking { PARKED, ACTIVE, MOVING }

data class Heater(val temperature: Float = 0f, val target: Float = 0f)

data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f)

data class Toolhead(
    val index: Int,
    val heater: Heater,
    val docking: Docking,
    val switchCount: Int,
    val filamentType: String,
    /** Opaque ARGB. */
    val filamentColor: Int,
    val hasFilament: Boolean,
)

data class Printer(
    /** Printer clock, in seconds. */
    val eventTime: Double,
    val status: PrintStatus,
    val message: String,
    val fileName: String,
    val filePosition: Long,
    val progress: Float,
    val currentLayer: Int,
    val totalLayers: Int,
    val totalDuration: Float,
    /** Nozzle position in G-code coordinates: per-head offsets already removed. */
    val position: Vec3,
    val velocity: Float,
    val speedFactor: Float,
    val heads: List<Toolhead>,
    val bed: Heater,
    /** Logical G-code tool (T0, T1...) to physical head. */
    val toolMap: List<Int>,
    /** Part cooling of the head in use, 0..1. */
    val fanSpeed: Float = 0f,
    /** Pieces on the bed; empty if the slicer did not label them. */
    val objects: List<PrintObject> = emptyList(),
    val excludedObjects: Set<String> = emptySet(),
    val currentObject: String = "",
    /** The print will pause once this layer is done. */
    val pauseAfterLayer: Int? = null,
    /** Null if the printer has no light. */
    val light: Boolean? = null,
) {
    val activeHead: Int get() = heads.firstOrNull { it.docking == Docking.ACTIVE }?.index ?: -1

    fun headFor(tool: Int): Int = toolMap.getOrElse(tool) { tool }
}
