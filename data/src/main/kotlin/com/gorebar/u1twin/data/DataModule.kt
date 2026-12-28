package com.gorebar.u1twin.data

import com.gorebar.u1twin.domain.repository.PrinterFinder
import com.gorebar.u1twin.domain.repository.PrinterRepository
import com.gorebar.u1twin.domain.repository.SettingsRepository
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val dataModule = module {
    single<PrinterRepository> {
        // Android/data/<package>/cache; null while the shared storage is not available.
        val cache = androidContext().run { externalCacheDir ?: cacheDir }
        PrinterRepositoryImpl(MoonrakerClient(cache.resolve("gcode")), DemoPrinter())
    }
    single<PrinterFinder> { LanPrinterFinder() }
    single<SettingsRepository> { SettingsRepositoryImpl(androidContext()) }
}
