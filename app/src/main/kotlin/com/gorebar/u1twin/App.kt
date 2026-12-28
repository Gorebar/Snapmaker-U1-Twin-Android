package com.gorebar.u1twin

import android.app.Application
import com.gorebar.u1twin.data.dataModule
import com.gorebar.u1twin.di.appModule
import com.gorebar.u1twin.monitor.PrintNotifications
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@App)
            modules(dataModule, appModule)
        }
        get<PrintNotifications>().createChannels()
    }
}
