package com.gorebar.u1twin.monitor

import com.gorebar.u1twin.domain.repository.SettingsRepository
import com.gorebar.u1twin.domain.usecase.ObservePrintUseCase
import com.gorebar.u1twin.domain.watch.PrintSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Last known print, shared by the monitor and the widget. */
class PrintStatusStore(
    private val settings: SettingsRepository,
    private val observePrint: ObservePrintUseCase,
) {
    private val current = MutableStateFlow(PrintSnapshot())
    val snapshot: StateFlow<PrintSnapshot> = current

    /** True while the monitor keeps [snapshot] up to date. */
    @Volatile
    var monitored = false

    fun publish(snapshot: PrintSnapshot) {
        current.value = snapshot
    }

    /** Asks the printer once, unless the monitor is already doing it. */
    suspend fun refresh() {
        if (monitored) return
        val source = settings.source.first()
        val fresh = source?.let {
            withTimeoutOrNull(REFRESH_TIMEOUT_MS) { observePrint(it).first { print -> print.online } }
        }
        if (!monitored) current.value = fresh ?: current.value.copy(online = false)
    }

    private companion object {
        const val REFRESH_TIMEOUT_MS = 8_000L
    }
}
