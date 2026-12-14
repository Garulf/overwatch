package com.garulf.overwatch.http

import java.io.IOException
import java.io.OutputStream

internal interface EventSink {
    /** Blocking socket I/O: never call on the main thread. Returns false once the client is gone. */
    fun send(event: String, data: String): Boolean

    fun isOpen(): Boolean

    /** Runs [block] once when the stream ends, or immediately if it already has. */
    fun onClose(block: () -> Unit)

    /** Ends the stream and closes its socket; the client sees the connection end. */
    fun close()
}

internal class SocketEventSink(
    private val output: OutputStream,
    private val closeSocket: () -> Unit,
    private val onEnded: (SocketEventSink) -> Unit,
) : EventSink {
    private val writeLock = Any()
    private val closeLock = Any()
    private val closeListeners = mutableListOf<() -> Unit>()

    @Volatile
    private var open = true

    override fun send(event: String, data: String): Boolean =
        write(frame(event, data))

    fun sendHeartbeat(): Boolean = write(HEARTBEAT)

    override fun isOpen(): Boolean = open

    override fun onClose(block: () -> Unit) {
        val runNow = synchronized(closeLock) {
            if (open) closeListeners += block
            !open
        }
        if (runNow) block()
    }

    override fun close() {
        val listeners = synchronized(closeLock) {
            if (!open) return
            open = false
            closeListeners.toList().also { closeListeners.clear() }
        }
        closeSocket()
        onEnded(this)
        listeners.forEach { it() }
    }

    private fun write(bytes: ByteArray): Boolean {
        if (!open) return false
        try {
            synchronized(writeLock) {
                output.write(bytes)
                output.flush()
            }
        } catch (_: IOException) {
            close()
            return false
        }
        return true
    }

    private fun frame(event: String, data: String): ByteArray =
        buildString {
            append("event: ").append(event).append('\n')
            data.split("\r\n", "\n").forEach { append("data: ").append(it).append('\n') }
            append('\n')
        }.toByteArray(Charsets.UTF_8)

    private companion object {
        val HEARTBEAT = ": hb\n\n".toByteArray(Charsets.UTF_8)
    }
}
