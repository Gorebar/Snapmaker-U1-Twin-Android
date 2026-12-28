package com.gorebar.u1twin.domain.usecase

import com.gorebar.u1twin.domain.model.PrinterSource
import com.gorebar.u1twin.domain.repository.PrinterRepository
import com.gorebar.u1twin.domain.repository.SettingsRepository

/** Checks the address before saving it, so a typo never replaces a working printer. */
class ConnectPrinterUseCase(
    private val printers: PrinterRepository,
    private val settings: SettingsRepository,
) {
    suspend operator fun invoke(address: String) {
        val host = normalizeHost(address) ?: throw InvalidHostException()
        val source = PrinterSource.Network(host)
        printers.check(source)
        settings.setSource(source)
    }
}

class InvalidHostException : IllegalArgumentException()

/** Accepts "192.168.1.5", "http://192.168.1.5/", "u1.local:7125"; returns host[:port] or null. */
fun normalizeHost(address: String): String? = address.trim()
    .removePrefix("http://")
    .trimEnd('/')
    .takeIf { HOST.matches(it) }

private val HOST = Regex("""[A-Za-z0-9]([A-Za-z0-9.\-]*[A-Za-z0-9])?(:\d{1,5})?""")
