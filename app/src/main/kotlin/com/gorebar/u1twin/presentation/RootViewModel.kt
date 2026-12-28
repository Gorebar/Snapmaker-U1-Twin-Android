package com.gorebar.u1twin.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gorebar.u1twin.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

abstract class RootViewModel : ViewModel() {
    abstract val viewState: StateFlow<ViewState>

    enum class ViewState { LOADING, CONNECT, TWIN }
}

class RootViewModelImpl(settings: SettingsRepository) : RootViewModel() {
    override val viewState = settings.source
        .map { if (it == null) ViewState.CONNECT else ViewState.TWIN }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ViewState.LOADING)
}
