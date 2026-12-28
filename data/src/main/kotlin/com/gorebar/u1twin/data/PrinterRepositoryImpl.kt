package com.gorebar.u1twin.data

import com.gorebar.u1twin.domain.gcode.Toolpath
import com.gorebar.u1twin.domain.model.LocalFile
import com.gorebar.u1twin.domain.model.PastPrint
import com.gorebar.u1twin.domain.model.PrintFile
import com.gorebar.u1twin.domain.model.PrinterCommand
import com.gorebar.u1twin.domain.model.PrinterLink
import com.gorebar.u1twin.domain.model.PrinterSource
import com.gorebar.u1twin.domain.repository.PrinterRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.lang.ref.WeakReference

internal class PrinterRepositoryImpl(
    private val moonraker: MoonrakerClient,
    private val demo: DemoPrinter,
) : PrinterRepository {
    private val loading = Mutex()
    private val progress = MutableStateFlow(0f)
    private var lastPath = WeakReference<Toolpath>(null)
    private var lastVersion: MoonrakerClient.FileVersion? = null

    override fun observe(source: PrinterSource, motion: Boolean): Flow<PrinterLink> = when (source) {
        PrinterSource.Demo -> demo.observe()
        is PrinterSource.Network -> moonraker.observe(source.host, motion)
    }

    override suspend fun loadToolpath(
        source: PrinterSource,
        fileName: String,
        onProgress: (Float) -> Unit,
    ): Toolpath = when (source) {
        PrinterSource.Demo -> withContext(Dispatchers.Default) { demo.toolpath }
        is PrinterSource.Network -> loadShared(source.host, fileName, onProgress)
    }

    /** The screen and the notification want the same file at once: download it and keep it in memory only once. */
    private suspend fun loadShared(host: String, fileName: String, onProgress: (Float) -> Unit): Toolpath =
        coroutineScope {
            val relay = launch { progress.collect(onProgress) }
            try {
                loading.withLock {
                    val version = moonraker.fileVersion(host, fileName)
                    lastPath.get()?.takeIf { version == lastVersion }
                        ?: moonraker.loadToolpath(version) { progress.value = it }.also {
                            lastPath = WeakReference(it)
                            lastVersion = version
                        }
                }
            } finally {
                progress.value = 0f
                relay.cancel()
            }
        }

    override suspend fun filamentGrams(source: PrinterSource, fileName: String): List<Float> = when (source) {
        PrinterSource.Demo -> DEMO_GRAMS
        is PrinterSource.Network -> moonraker.filamentGrams(source.host, fileName)
    }

    override suspend fun check(source: PrinterSource) {
        if (source is PrinterSource.Network) moonraker.check(source.host)
    }

    override suspend fun send(source: PrinterSource, command: PrinterCommand) = when (source) {
        PrinterSource.Demo -> demo.obey(command)
        is PrinterSource.Network -> moonraker.send(source.host, command)
    }

    override suspend fun files(source: PrinterSource): List<PrintFile> = when (source) {
        PrinterSource.Demo -> demo.files()
        is PrinterSource.Network -> moonraker.files(source.host)
    }

    override suspend fun history(source: PrinterSource): List<PastPrint> = when (source) {
        PrinterSource.Demo -> demo.history()
        is PrinterSource.Network -> moonraker.history(source.host)
    }

    override suspend fun thumbnail(source: PrinterSource, path: String): ByteArray = when (source) {
        PrinterSource.Demo -> throw IOException("The demo has no pictures")
        is PrinterSource.Network -> moonraker.thumbnail(source.host, path)
    }

    override fun camera(source: PrinterSource): Flow<ByteArray> = when (source) {
        PrinterSource.Demo -> emptyFlow()
        is PrinterSource.Network -> moonraker.camera(source.host)
    }

    override suspend fun upload(source: PrinterSource, file: LocalFile, onProgress: (Float) -> Unit): String = when (source) {
        PrinterSource.Demo -> throw IOException("The demo stores no files")
        is PrinterSource.Network -> {
            val name = freeName(file.name, moonraker.files(source.host).map { it.path })
            moonraker.upload(source.host, file, name, onProgress)
        }
    }
}
