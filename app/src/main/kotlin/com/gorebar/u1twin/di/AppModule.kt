package com.gorebar.u1twin.di

import com.gorebar.u1twin.domain.usecase.ConnectPrinterUseCase
import com.gorebar.u1twin.domain.usecase.ObservePrintUseCase
import com.gorebar.u1twin.monitor.PrintNotifications
import com.gorebar.u1twin.monitor.PrintStatusStore
import com.gorebar.u1twin.presentation.ConnectViewModel
import com.gorebar.u1twin.presentation.ConnectViewModelImpl
import com.gorebar.u1twin.presentation.LibraryViewModel
import com.gorebar.u1twin.presentation.LibraryViewModelImpl
import com.gorebar.u1twin.presentation.RootViewModel
import com.gorebar.u1twin.presentation.RootViewModelImpl
import com.gorebar.u1twin.presentation.TwinViewModel
import com.gorebar.u1twin.presentation.TwinViewModelImpl
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val appModule = module {
    factory { ConnectPrinterUseCase(get(), get()) }
    factory { ObservePrintUseCase(get()) }
    single { PrintStatusStore(get(), get()) }
    single { PrintNotifications(androidContext()) }
    viewModel<RootViewModel> { RootViewModelImpl(get()) }
    viewModel<ConnectViewModel> { ConnectViewModelImpl(get(), get(), get()) }
    viewModel<LibraryViewModel> { LibraryViewModelImpl(get(), get()) }
    viewModel<TwinViewModel> { TwinViewModelImpl(get(), get()) }
}
