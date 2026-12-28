package com.gorebar.u1twin.domain.repository

import com.gorebar.u1twin.domain.gcode.Toolpath
import com.gorebar.u1twin.domain.model.FoundPrinter
import com.gorebar.u1twin.domain.model.LocalFile
import com.gorebar.u1twin.domain.model.PastPrint
import com.gorebar.u1twin.domain.model.PrintFile
import com.gorebar.u1twin.domain.model.PrinterCommand
import com.gorebar.u1twin.domain.model.PrinterLink
import com.gorebar.u1twin.domain.model.PrinterSource
import kotlinx.coroutines.flow.Flow

interface PrinterRepository {
    /**
     * Live state; reconnects by itself until the collector stops. Without [motion] there are no positions,
     * temperatures or durations, and the printer only talks when the print really changes.
     */
    fun observe(source: PrinterSource, motion: Boolean = true): Flow<PrinterLink>

    /** Downloads and parses a print file. [onProgress] goes from 0 to 1. */
    suspend fun loadToolpath(source: PrinterSource, fileName: String, onProgress: (Float) -> Unit): Toolpath

    /** Grams of filament per logical tool, as estimated by the slicer. */
    suspend fun filamentGrams(source: PrinterSource, fileName: String): List<Float>

    /** Fails if there is no Moonraker printer at that address. */
    suspend fun check(source: PrinterSource)

    /**
     * Returns once the printer is done with it, which takes a while for a pause. Never retried: a command
     * that got lost on the way back would run twice.
     */
    suspend fun send(source: PrinterSource, command: PrinterCommand)

    /** Newest first. */
    suspend fun files(source: PrinterSource): List<PrintFile>

    /** Newest first. */
    suspend fun history(source: PrinterSource): List<PastPrint>

    /** Encoded image. */
    suspend fun thumbnail(source: PrinterSource, path: String): ByteArray

    /** Encoded pictures, one every second or two. The camera is on only while someone collects. */
    fun camera(source: PrinterSource): Flow<ByteArray>

    /** Stores a file in the printer, never over another one, and returns its path there. */
    suspend fun upload(source: PrinterSource, file: LocalFile, onProgress: (Float) -> Unit): String
}

interface PrinterFinder {
    /** Printers in the local network, as they show up. Searches only while collected. */
    fun search(): Flow<List<FoundPrinter>>
}

interface SettingsRepository {
    /** Null until the user picks a printer. */
    val source: Flow<PrinterSource?>
    val lastHost: Flow<String>

    /** Whether prints are followed with the app closed. */
    val watchPrints: Flow<Boolean>
    suspend fun setSource(source: PrinterSource?)
    suspend fun setWatchPrints(watch: Boolean)
}
