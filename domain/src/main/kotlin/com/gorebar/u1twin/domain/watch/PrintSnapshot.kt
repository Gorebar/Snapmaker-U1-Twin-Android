package com.gorebar.u1twin.domain.watch

import com.gorebar.u1twin.domain.model.PrintStatus

/** A print at a glance, for notifications and widgets. Changes only when something worth showing does. */
data class PrintSnapshot(
    val online: Boolean = false,
    val status: PrintStatus = PrintStatus.STANDBY,
    val message: String = "",
    val fileName: String = "",
    val percent: Int = 0,
    val layer: Int = 0,
    val totalLayers: Int = 0,
    /** Epoch milliseconds, null while unknown or paused. */
    val finishAt: Long? = null,
    val heads: List<Head> = emptyList(),
    val segments: List<Segment> = emptyList(),
    /** Head of this print that is out of filament, -1 if none. */
    val emptyHead: Int = -1,
) {
    data class Head(val color: Int, val active: Boolean)
    data class Segment(val color: Int, val length: Int)

    val busy: Boolean get() = status == PrintStatus.PRINTING || status == PrintStatus.PAUSED
}

enum class PrintAlert { FINISHED, PAUSED, OUT_OF_FILAMENT, ERROR }

/** What to tell the user when a print goes from [before] to [after]; cancelling is their own doing. */
fun alertBetween(before: PrintSnapshot, after: PrintSnapshot): PrintAlert? {
    if (!before.busy || !after.online) return null
    val statusChanged = before.status != after.status
    return when (after.status) {
        PrintStatus.COMPLETE -> PrintAlert.FINISHED
        PrintStatus.ERROR -> PrintAlert.ERROR
        PrintStatus.PAUSED -> when {
            after.emptyHead >= 0 && (statusChanged || before.emptyHead < 0) -> PrintAlert.OUT_OF_FILAMENT
            statusChanged -> PrintAlert.PAUSED
            else -> null
        }
        else -> null
    }
}
