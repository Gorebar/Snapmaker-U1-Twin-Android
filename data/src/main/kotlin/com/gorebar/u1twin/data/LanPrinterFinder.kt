package com.gorebar.u1twin.data

import com.gorebar.u1twin.domain.model.FoundPrinter
import com.gorebar.u1twin.domain.repository.PrinterFinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * Asks with mDNS for printers. Not with Android's NsdManager: the answer of the U1 (firmware 2.2.0) carries a
 * malformed NSEC record and Android throws the whole answer away.
 */
internal class LanPrinterFinder : PrinterFinder {
    override fun search(): Flow<List<FoundPrinter>> = flow {
        val found = linkedMapOf<String, FoundPrinter>()
        val group = InetAddress.getByAddress(byteArrayOf(224.toByte(), 0, 0, 251.toByte()))
        val answer = DatagramPacket(ByteArray(9000), 9000)
        while (true) {
            try {
                DatagramSocket().use { socket ->
                    socket.soTimeout = WAIT_MS
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        socket.send(DatagramPacket(QUERY, QUERY.size, group, 5353))
                        try {
                            while (true) {
                                answer.length = answer.data.size
                                socket.receive(answer)
                                val host = answer.address.hostAddress ?: continue
                                val name = printerName(answer.data.copyOf(answer.length)) ?: continue
                                if (found.put(host, FoundPrinter(name, host)) == null) emit(found.values.toList())
                            }
                        } catch (_: SocketTimeoutException) {
                            // Everyone who is there has answered: ask again.
                        }
                    }
                }
            } catch (_: IOException) {
                // No network right now.
                delay(WAIT_MS.toLong())
            }
        }
    }.flowOn(Dispatchers.IO)

    private companion object {
        const val WAIT_MS = 1500

        /** One question, `_snapmaker._tcp.local`, to be answered straight to us and not to everyone. */
        val QUERY = byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0) +
            listOf("_snapmaker", "_tcp", "local").flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() } +
            byteArrayOf(0, 0, 12, 0x80.toByte(), 1)
    }
}

/** What the printer calls itself, or null if the answer is not from a Snapmaker. */
internal fun printerName(answer: ByteArray): String? {
    val text = String(answer, Charsets.ISO_8859_1)
    if ("_snapmaker" !in text) return null
    // Texts travel as one byte with the length and then key=value.
    val start = text.indexOf(NAME_KEY)
    if (start < 1) return "Snapmaker"
    val end = (start + text[start - 1].code).coerceIn(start + NAME_KEY.length, answer.size)
    return String(answer, start + NAME_KEY.length, end - start - NAME_KEY.length, Charsets.UTF_8).ifBlank { "Snapmaker" }
}

private const val NAME_KEY = "device_name="
