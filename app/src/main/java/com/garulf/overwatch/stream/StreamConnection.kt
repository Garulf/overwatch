package com.garulf.overwatch.stream

import com.garulf.overwatch.gamestream.ServerInfo
import com.limelight.binding.video.MediaCodecDecoderRenderer
import com.limelight.nvstream.NvConnectionListener
import com.limelight.nvstream.av.audio.AudioRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val STOP_TIMEOUT_MS = 10_000L

/** A game the PC has ready, waiting for a surface to show it on. */
internal class ReadyStream(
    private val address: String,
    private val server: ServerInfo,
    private val sessionUrl: String?,
    val plan: StreamPlan,
    private val riKey: ByteArray,
    private val riKeyId: Int,
    val refreshRate: Float,
) {
    fun connect(
        ticket: ConnectionTicket,
        decoder: MediaCodecDecoderRenderer,
        audio: AudioRenderer,
        listener: NvConnectionListener,
    ): Int? = NativeStream.start(
        ticket, address, server, sessionUrl, plan, riKey, riKeyId,
        decoder.preferredColorSpace, decoder.preferredColorRange, decoder.capabilities,
        decoder, audio, listener,
    )
}

/** Starts and stops connections on threads of their own, because both block. */
internal class StreamConnections(private val stopNative: (ConnectionTicket) -> Unit) {
    private var stopping: Thread? = null

    /** [connect] returns 0 once connected, or null if the connection was dropped before it began. */
    fun start(connect: () -> Int?, onFailed: () -> Unit) {
        Thread({
            val result = connect()
            if (result != null && result != 0) onFailed()
        }, "stream-start").start()
    }

    fun stop(ticket: ConnectionTicket) {
        stopping = Thread({ stopNative(ticket) }, "stream-stop").apply { start() }
    }

    /** Waits for the last stop. Returns false if it hangs. */
    suspend fun fullyStopped(): Boolean = withContext(Dispatchers.IO) {
        stopping?.join(STOP_TIMEOUT_MS)
        stopping?.isAlive != true
    }
}
