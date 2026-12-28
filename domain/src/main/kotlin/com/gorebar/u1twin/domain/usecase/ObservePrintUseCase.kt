package com.gorebar.u1twin.domain.usecase

import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.model.Printer
import com.gorebar.u1twin.domain.model.PrinterLink
import com.gorebar.u1twin.domain.model.PrinterSource
import com.gorebar.u1twin.domain.repository.PrinterRepository
import com.gorebar.u1twin.domain.watch.PrintPlan
import com.gorebar.u1twin.domain.watch.PrintSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.roundToInt

/** Follows a print without its motion, so the phone can sleep between changes. */
class ObservePrintUseCase(
    private val printers: PrinterRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {
    operator fun invoke(source: PrinterSource): Flow<PrintSnapshot> = channelFlow {
        val plan = MutableStateFlow<PrintPlan?>(null)
        var loading: Job? = null
        var plannedFile = ""
        var printer: Printer? = null
        var snapshot = PrintSnapshot()
        var estimatedFor: Any? = null

        fun plan(next: Printer) {
            val newPrint = next.status == PrintStatus.PRINTING && printer?.status !in ACTIVE
            if (next.fileName == plannedFile && !newPrint) return
            plannedFile = next.fileName
            plan.value = null
            loading?.cancel()
            if (next.fileName.isEmpty()) return
            loading = launch {
                while (true) {
                    try {
                        val path = printers.loadToolpath(source, next.fileName) {}
                        plan.value = withContext(Dispatchers.Default) { PrintPlan.from(path) }
                        return@launch
                    } catch (_: OutOfMemoryError) {
                        // Huge file, small phone: follow the print without finish time and colours.
                        return@launch
                    } catch (_: IOException) {
                        delay(RETRY_MS)
                    }
                }
            }
        }

        combine(printers.observe(source, motion = false), plan) { link, currentPlan -> link to currentPlan }
            .collect { (link, currentPlan) ->
                if (link !is PrinterLink.Online) {
                    snapshot = snapshot.copy(online = false)
                } else {
                    val current = link.printer
                    plan(current)
                    printer = current
                    // The slicer only knows the time at certain points. Turned into a clock time when the
                    // layer starts, it stays right for the whole layer without updating anything.
                    val estimateKey = listOf(current.status, current.currentLayer, current.speedFactor, currentPlan)
                    val finishAt = if (estimateKey == estimatedFor) snapshot.finishAt else {
                        currentPlan?.remainingMinutes(current.currentLayer)
                            ?.takeIf { current.status == PrintStatus.PRINTING }
                            ?.let { now() + (it * 60_000 / current.speedFactor.coerceAtLeast(.1f)).toLong() }
                    }
                    estimatedFor = estimateKey
                    snapshot = current.toSnapshot(currentPlan, finishAt)
                }
                send(snapshot)
            }
    }.distinctUntilChanged()

    private fun Printer.toSnapshot(plan: PrintPlan?, finishAt: Long?): PrintSnapshot {
        val used = plan?.tools?.map(::headFor) ?: listOf(activeHead)
        return PrintSnapshot(
            online = true,
            status = status,
            message = message,
            fileName = fileName,
            percent = (progress * 100).roundToInt().coerceIn(0, 100),
            layer = currentLayer,
            totalLayers = totalLayers,
            finishAt = finishAt,
            heads = heads.map { PrintSnapshot.Head(it.filamentColor, it.index == activeHead) },
            segments = plan?.segments.orEmpty().map {
                PrintSnapshot.Segment(heads.getOrNull(headFor(it.tool))?.filamentColor ?: 0, it.length)
            },
            emptyHead = heads.firstOrNull { it.index in used && !it.hasFilament }?.index ?: -1,
        )
    }

    private companion object {
        val ACTIVE = setOf(PrintStatus.PRINTING, PrintStatus.PAUSED)
        const val RETRY_MS = 15_000L
    }
}
