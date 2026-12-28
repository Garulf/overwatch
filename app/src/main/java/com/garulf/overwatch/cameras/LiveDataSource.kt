package com.garulf.overwatch.cameras

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException
import java.io.InterruptedIOException
import java.nio.ByteBuffer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

private const val SILENCE_MS = 10_000L
private const val MAX_WAITING_BYTES = 8L * 1024 * 1024
private const val VIDEO_H264 = "avc1.640029,avc1.64002A,avc1.640033"
private const val VIDEO_H265 = "hvc1.1.6.L153.B0"
private const val AUDIO = "mp4a.40.2,mp4a.40.5,flac,opus"

internal fun liveCodecs(h265: Boolean, sound: Boolean): String =
    listOfNotNull(VIDEO_H264, VIDEO_H265.takeIf { h265 }, AUDIO.takeIf { sound }).joinToString(",")

private sealed interface Part {
    class Data(val bytes: ByteString) : Part
    class Ended(val error: IOException) : Part
}

private class LiveSocket(private val codecs: String) : WebSocketListener() {
    val parts = LinkedBlockingQueue<Part>()
    val waiting = AtomicLong()

    override fun onOpen(webSocket: WebSocket, response: Response) {
        webSocket.send(buildJsonObject { put("type", "mse"); put("value", codecs) }.toString())
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        val message = runCatching { Json.parseToJsonElement(text) }.getOrNull()
        if (message.value("type")?.contentOrNull == "error") {
            fail(webSocket, IOException("Frigate can't play this stream: ${message.value("value")?.contentOrNull}"))
        }
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        if (waiting.addAndGet(bytes.size.toLong()) > MAX_WAITING_BYTES) fail(webSocket, IOException("The live stream fell behind"))
        else parts.add(Part.Data(bytes))
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = fail(webSocket, IOException("The live stream ended"))

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        parts.add(Part.Ended(t as? IOException ?: IOException(t)))
    }

    private fun fail(webSocket: WebSocket, error: IOException) {
        parts.add(Part.Ended(error))
        webSocket.cancel()
    }
}

@OptIn(UnstableApi::class)
internal class LiveDataSource(
    private val http: OkHttpClient,
    private val request: Request,
    private val codecs: String,
    private val silenceMs: Long = SILENCE_MS,
) : BaseDataSource(true) {
    private var uri: Uri? = null
    private var connection: Pair<WebSocket, LiveSocket>? = null
    private var chunk: ByteBuffer? = null

    override fun open(dataSpec: DataSpec): Long {
        if (dataSpec.position != 0L) throw IOException("A live stream can't be rewound")
        transferInitializing(dataSpec)
        uri = dataSpec.uri
        val socket = LiveSocket(codecs)
        connection = http.newWebSocket(request, socket) to socket
        transferStarted(dataSpec)
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val current = chunk?.takeIf { it.hasRemaining() } ?: next().also { chunk = it }
        val count = minOf(length, current.remaining())
        current.get(buffer, offset, count)
        bytesTransferred(count)
        return count
    }

    private fun next(): ByteBuffer {
        val socket = connection?.second ?: throw IOException("The live stream is closed")
        while (true) {
            val part = try {
                socket.parts.poll(silenceMs, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                throw InterruptedIOException()
            }
            when (part) {
                null -> throw IOException("The live stream went silent")
                is Part.Ended -> throw part.error
                is Part.Data -> {
                    socket.waiting.addAndGet(-part.bytes.size.toLong())
                    if (part.bytes.size > 0) return part.bytes.asByteBuffer()
                }
            }
        }
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        val (webSocket, _) = connection ?: return
        connection = null
        chunk = null
        uri = null
        webSocket.cancel()
        transferEnded()
    }
}
