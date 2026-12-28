package com.gorebar.u1twin.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.gorebar.u1twin.domain.model.PrinterSource
import com.gorebar.u1twin.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.settings by preferencesDataStore("settings")

internal class SettingsRepositoryImpl(private val context: Context) : SettingsRepository {
    override val source: Flow<PrinterSource?> = context.settings.data.map { settings ->
        when (settings[MODE]) {
            DEMO -> PrinterSource.Demo
            NETWORK -> settings[HOST]?.let(PrinterSource::Network)
            else -> null
        }
    }.distinctUntilChanged()

    override val lastHost: Flow<String> = context.settings.data.map { it[HOST].orEmpty() }.distinctUntilChanged()

    override val watchPrints: Flow<Boolean> = context.settings.data.map { it[WATCH] ?: false }.distinctUntilChanged()

    override suspend fun setWatchPrints(watch: Boolean) {
        context.settings.edit { it[WATCH] = watch }
    }

    override suspend fun setSource(source: PrinterSource?) {
        context.settings.edit { settings ->
            when (source) {
                null -> settings.remove(MODE)
                PrinterSource.Demo -> settings[MODE] = DEMO
                is PrinterSource.Network -> {
                    settings[MODE] = NETWORK
                    settings[HOST] = source.host
                }
            }
        }
    }

    private companion object {
        val MODE = stringPreferencesKey("mode")
        val HOST = stringPreferencesKey("host")
        val WATCH = booleanPreferencesKey("watch_prints")
        const val DEMO = "demo"
        const val NETWORK = "network"
    }
}
