package com.gorebar.u1twin.data

import com.gorebar.u1twin.domain.gcode.GcodeParser
import com.gorebar.u1twin.domain.gcode.Toolpath
import com.gorebar.u1twin.domain.model.LocalFile
import com.gorebar.u1twin.domain.model.PastPrint
import com.gorebar.u1twin.domain.model.PrintFile
import com.gorebar.u1twin.domain.model.PrinterCommand
import com.gorebar.u1twin.domain.model.PrinterLink
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.BufferedSink

internal class MoonrakerClient(gcodeCache: File) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .pingInterval(10, TimeUnit.SECONDS)
        .build()

    /** Keeps the G-code on disk, compressed as it came: the printer's network is slow. */
    private val gcodeHttp = http.newBuilder().cache(Cache(gcodeCache, GCODE_CACHE_BYTES)).build()

    fun observe(host: String, motion: Boolean): Flow<PrinterLink> = flow {
        var failures = 0
        emit(PrinterLink.Connecting)
        while (true) {
            emitAll(
                session(host, if (motion) FULL_SUBSCRIPTION else LIGHT_SUBSCRIPTION)
                    .onEach { failures = 0 }
                    .catch { if (it is IOException) emit(PrinterLink.Offline(it.message.orEmpty())) else throw it },
            )
            delay((1000L shl failures).coerceAtMost(8000))
            failures = (failures + 1).coerceAtMost(3)
        }
    }

    private fun session(host: String, subscription: JsonObject): Flow<PrinterLink> = callbackFlow {
        val status = PrinterStatus()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(
                    buildJsonObject {
                        put("jsonrpc", "2.0")
                        put("method", "printer.objects.subscribe")
                        putJsonObject("params") { put("objects", subscription) }
                        put("id", 1)
                    }.toString(),
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                val result = message["result"] as? JsonObject
                val params = message["params"].array()
                when {
                    message["error"] is JsonObject ->
                        close(IOException((message["error"] as JsonObject)["message"].text()))
                    result != null -> publish(result["status"] as? JsonObject, result["eventtime"].double())
                    message["method"].text() == "notify_status_update" ->
                        publish(params.getOrNull(0) as? JsonObject, params.getOrNull(1).double())
                    // The subscription dies with Klipper: start over.
                    message["method"].text() in KLIPPER_LOST -> close(IOException("Klipper stopped"))
                }
            }

            private fun publish(update: JsonObject?, eventTime: Double) {
                status.merge(update ?: return)
                trySendBlocking(PrinterLink.Online(status.toPrinter(eventTime)))
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                close(IOException("Connection closed"))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                close(t as? IOException ?: IOException(t))
            }
        }
        val socket = http.newWebSocket(Request(url(host, "websocket")), listener)
        awaitClose { socket.cancel() }
    }

    suspend fun check(host: String) {
        val info = getJson(url(host, "server/info"))
        if ("klippy_state" !in info) throw IOException("Not a Moonraker printer")
    }

    /** What identifies a file's contents, as the same name can be sliced again. */
    data class FileVersion(val url: HttpUrl, val size: Long, val modified: String?)

    suspend fun fileVersion(host: String, fileName: String): FileVersion = runInterruptible(Dispatchers.IO) {
        val url = url(host, "server/files/gcodes").newBuilder().addPathSegments(fileName).build()
        // Compressed answers, OkHttp's default, do not tell the size.
        http.newCall(Request.Builder().url(url).head().header("Accept-Encoding", "identity").build())
            .execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                FileVersion(url, response.header("Content-Length")?.toLongOrNull() ?: 0, response.header("Last-Modified"))
            }
    }

    suspend fun loadToolpath(file: FileVersion, onProgress: (Float) -> Unit): Toolpath =
        withContext(Dispatchers.IO) {
            val context = currentCoroutineContext()
            // Always asks whether the copy is still good. noCache() would ignore the copy instead.
            val request = Request.Builder().url(file.url)
                .cacheControl(CacheControl.Builder().maxAge(0, TimeUnit.SECONDS).build()).build()
            gcodeHttp.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                GcodeParser().parse(response.body.byteStream()) { read ->
                    context.ensureActive()
                    if (file.size > 0) onProgress(read.toFloat() / file.size)
                }
            }
        }

    suspend fun filamentGrams(host: String, fileName: String): List<Float> = metadata(host, fileName)["filament_weight"].floats()

    private suspend fun metadata(host: String, fileName: String): JsonObject =
        getJson(url(host, "server/files/metadata").newBuilder().addQueryParameter("filename", fileName).build())

    suspend fun send(host: String, command: PrinterCommand) {
        val metadata = if (command is PrinterCommand.Start) metadata(host, command.fileName) else null
        checkAccepted(call(host, command.toRpc(metadata)))
    }

    /** One connection per call: they are rare, and it keeps the live one simple. */
    private suspend fun call(host: String, rpc: Rpc): JsonObject = withTimeoutOrNull(COMMAND_TIMEOUT_MS) {
        suspendCancellableCoroutine { answer ->
            val listener = object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(
                        buildJsonObject {
                            put("jsonrpc", "2.0")
                            put("method", rpc.method)
                            put("params", rpc.params)
                            put("id", 1)
                        }.toString(),
                    )
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val message = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                    if (message["id"].int() != 1 || !answer.isActive) return
                    answer.resume(message)
                    webSocket.close(1000, null)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = fail(IOException("Connection closed"))

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
                    fail(t as? IOException ?: IOException(t))

                private fun fail(error: IOException) {
                    if (answer.isActive) answer.resumeWithException(error)
                }
            }
            val socket = http.newWebSocket(Request(url(host, "websocket")), listener)
            answer.invokeOnCancellation { socket.cancel() }
        }
    } ?: throw IOException("No answer")

    suspend fun files(host: String): List<PrintFile> {
        val files = mutableListOf<PrintFile>()
        val folders = ArrayDeque(listOf(""))
        while (folders.isNotEmpty()) {
            val folder = folders.removeFirst()
            val url = url(host, "server/files/directory").newBuilder()
                .addQueryParameter("path", "gcodes/$folder".trimEnd('/'))
                .addQueryParameter("extended", "true")
                .build()
            val listing = getJson(url)
            listing["files"].array().mapNotNull { it as? JsonObject }
                .filter { it["filename"].text().endsWith(".gcode", ignoreCase = true) }
                .mapTo(files) { parseFile(it, folder) }
            // Hidden ones hold thumbnails and the USB stick.
            listing["dirs"].array().map { (it as? JsonObject)?.get("dirname").text() }
                .filter { it.isNotEmpty() && !it.startsWith(".") }
                .mapTo(folders) { "$folder$it/" }
        }
        return files.sortedByDescending { it.modified }
    }

    suspend fun history(host: String): List<PastPrint> {
        val url = url(host, "server/history/list").newBuilder()
            .addQueryParameter("limit", HISTORY_LIMIT.toString())
            .addQueryParameter("order", "desc")
            .build()
        return getJson(url)["jobs"].array().mapNotNull { it as? JsonObject }.map(::parsePastPrint)
    }

    suspend fun thumbnail(host: String, path: String): ByteArray = runInterruptible(Dispatchers.IO) {
        val url = url(host, "server/files/gcodes").newBuilder().addPathSegments(path).build()
        http.newCall(Request(url)).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body.bytes()
        }
    }

    fun camera(host: String): Flow<ByteArray> = flow {
        // The last picture of the previous time is still there, and it is not live.
        var modified = picture(host, null)?.second
        try {
            while (true) {
                // Again when it goes quiet: any other app can switch it off.
                checkAccepted(call(host, START_CAMERA))
                var quiet = 0
                while (quiet < CAMERA_PATIENCE) {
                    val picture = picture(host, modified)
                    if (picture == null) quiet++ else {
                        quiet = 0
                        modified = picture.second
                        emit(picture.first)
                    }
                    delay(CAMERA_POLL_MS)
                }
            }
        } finally {
            withContext(NonCancellable) {
                try {
                    withTimeoutOrNull(5_000) { call(host, STOP_CAMERA) }
                } catch (_: IOException) {
                    // Out of reach: nothing else to do.
                }
            }
        }
    }

    /** Bytes and date, or null if there is nothing newer than [since]. */
    private suspend fun picture(host: String, since: String?): Pair<ByteArray, String?>? = runInterruptible(Dispatchers.IO) {
        val request = Request.Builder().url(url(host, "server/files/camera/monitor.jpg"))
        if (since != null) request.header("If-Modified-Since", since)
        http.newCall(request.build()).execute().use { response ->
            val modified = response.header("Last-Modified")
            when {
                response.code == 304 || response.code == 404 || since != null && modified == since -> null
                !response.isSuccessful -> throw IOException("HTTP ${response.code}")
                else -> response.body.bytes() to modified
            }
        }
    }

    suspend fun upload(host: String, file: LocalFile, name: String, onProgress: (Float) -> Unit): String =
        runInterruptible(Dispatchers.IO) {
            val content = object : RequestBody() {
                override fun contentType() = "application/octet-stream".toMediaType()
                override fun contentLength() = file.size
                override fun writeTo(sink: BufferedSink) {
                    file.open().use { input ->
                        val buffer = ByteArray(1 shl 16)
                        var sent = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            sink.write(buffer, 0, read)
                            sent += read
                            if (file.size > 0) onProgress((sent.toFloat() / file.size).coerceAtMost(1f))
                        }
                    }
                }
            }
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("root", "gcodes")
                .addFormDataPart("file", name, content)
                .build()
            // The answer comes once the printer has read the whole file.
            http.newBuilder().readTimeout(2, TimeUnit.MINUTES).build()
                .newCall(Request.Builder().url(url(host, "server/files/upload")).post(body).build())
                .execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    name
                }
        }

    private suspend fun getJson(url: HttpUrl): JsonObject = runInterruptible(Dispatchers.IO) {
        http.newCall(Request(url)).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            try {
                Json.parseToJsonElement(response.body.string()).jsonObject["result"] as JsonObject
            } catch (e: Exception) {
                throw e as? IOException ?: IOException("Unexpected answer", e)
            }
        }
    }

    // OkHttp takes http:// for WebSockets too.
    private fun url(host: String, path: String): HttpUrl = try {
        "http://$host/$path".toHttpUrl()
    } catch (e: IllegalArgumentException) {
        throw IOException("Invalid address", e)
    }

    private companion object {
        /** A pause waits for the head to park. */
        const val COMMAND_TIMEOUT_MS = 120_000L
        const val GCODE_CACHE_BYTES = 500L * 1024 * 1024
        const val CAMERA_POLL_MS = 700L

        /** Polls without a new picture before asking for the camera again. */
        const val CAMERA_PATIENCE = 8

        // shortcut: totals cover the last 500 prints, add paging if someone needs more.
        const val HISTORY_LIMIT = 500
        val KLIPPER_LOST = setOf("notify_klippy_disconnected", "notify_klippy_shutdown")
    }
}
