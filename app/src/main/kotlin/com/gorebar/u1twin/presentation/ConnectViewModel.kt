package com.gorebar.u1twin.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gorebar.u1twin.domain.model.FoundPrinter
import com.gorebar.u1twin.domain.model.PrinterSource
import com.gorebar.u1twin.domain.repository.PrinterFinder
import com.gorebar.u1twin.domain.repository.SettingsRepository
import com.gorebar.u1twin.domain.usecase.ConnectPrinterUseCase
import com.gorebar.u1twin.domain.usecase.InvalidHostException
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

abstract class ConnectViewModel : ViewModel() {
    abstract val viewState: StateFlow<ViewState>

    /** Searches while collected; needs the local network permission. */
    abstract val nearby: Flow<List<FoundPrinter>>
    abstract fun onEvent(event: Event)

    sealed interface Event {
        data class AddressChanged(val address: String) : Event
        data object Connect : Event
        data object StartDemo : Event
    }

    enum class Error { INVALID_ADDRESS, UNREACHABLE }

    data class ViewState(
        val address: String = "",
        val connecting: Boolean = false,
        val error: Error? = null,
    )
}

class ConnectViewModelImpl(
    private val connectPrinter: ConnectPrinterUseCase,
    private val settings: SettingsRepository,
    finder: PrinterFinder,
) : ConnectViewModel() {
    override val nearby = finder.search()
    override val viewState = MutableStateFlow(ViewState())

    init {
        viewModelScope.launch {
            val last = settings.lastHost.first()
            viewState.update { if (it.address.isEmpty()) it.copy(address = last) else it }
        }
    }

    override fun onEvent(event: Event) {
        when (event) {
            is Event.AddressChanged -> viewState.update { it.copy(address = event.address, error = null) }
            Event.Connect -> connect()
            Event.StartDemo -> viewModelScope.launch { settings.setSource(PrinterSource.Demo) }
        }
    }

    private fun connect() {
        if (viewState.value.connecting) return
        viewState.update { it.copy(connecting = true, error = null) }
        viewModelScope.launch {
            val error = try {
                connectPrinter(viewState.value.address)
                null
            } catch (_: InvalidHostException) {
                Error.INVALID_ADDRESS
            } catch (_: IOException) {
                Error.UNREACHABLE
            }
            viewState.update { it.copy(connecting = false, error = error) }
        }
    }
}
