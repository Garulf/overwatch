package com.garulf.overwatch.sync.lan

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val PROTOCOL = 0x4f575301
private const val CONFIRMED = 1
private const val READY = 2
private const val PING_MS = 12_000L
private const val NONCE_BYTES = 32
private const val MAX_LABEL_BYTES = 192
internal const val MAX_FRAME_BYTES = 2 * 1024 * 1024

internal fun String.deviceLabel() = filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
    .trim().take(48).ifBlank { "TV" }

private fun hash(label: String, vararg fields: ByteArray): ByteArray {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(label.toByteArray())
    for (field in fields) {
        digest.update(ByteBuffer.allocate(4).putInt(field.size).array())
        digest.update(field)
    }
    return digest.digest()
}

internal class PairProof(val peer: LanPeer, val code: String)

internal class LanWire(private val socket: Socket) {
    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = DataOutputStream(socket.getOutputStream().buffered())

    fun request(pairingId: String) {
        output.writeInt(PROTOCOL)
        output.writeByte(pairingId.length)
        output.write(pairingId.toByteArray())
        output.flush()
    }

    fun readRequest(): String {
        check(input.readInt() == PROTOCOL)
        return read(input.readUnsignedByte()).decodeToString(throwOnInvalidSequence = true)
    }

    fun prove(ownId: String, name: String, remoteId: String, client: Boolean): PairProof {
        val localName = name.deviceLabel().toByteArray()
        val nonce = ByteArray(NONCE_BYTES).also { SecureRandom().nextBytes(it) }
        output.writeByte(localName.size)
        output.write(localName)
        output.write(hash("ow-sync/commit", ownId.toByteArray(), nonce))
        output.flush()
        val remoteName = read(input.readUnsignedByte().also { check(it in 1..MAX_LABEL_BYTES) })
        val commitment = read(NONCE_BYTES)

        // Both nonces are committed before either is revealed, so a relay cannot choose a matching code.
        output.write(nonce)
        output.flush()
        val remoteNonce = read(NONCE_BYTES)
        check(MessageDigest.isEqual(commitment, hash("ow-sync/commit", remoteId.toByteArray(), remoteNonce)))
        val own = hash("ow-sync/party", ownId.toByteArray(), localName, nonce)
        val remote = hash("ow-sync/party", remoteId.toByteArray(), remoteName, remoteNonce)
        val transcript = if (client) hash("ow-sync/v1", own, remote) else hash("ow-sync/v1", remote, own)
        val number = ByteBuffer.wrap(hash("ow-sync/compare", transcript)).int and Int.MAX_VALUE
        val code = (number % 1_000_000).toString().padStart(6, '0')
        val generation = hash("ow-sync/pair", transcript).base64Id()
        return PairProof(LanPeer(remoteId, remoteName.decodeToString(throwOnInvalidSequence = true).deviceLabel(), generation), code)
    }

    suspend fun confirm(approved: Deferred<Unit>) = coroutineScope {
        val answer = launch(Dispatchers.IO) {
            approved.await()
            writeSignal(CONFIRMED)
        }
        try {
            check(input.readUnsignedByte() == CONFIRMED)
            answer.join()
        } finally {
            answer.cancel()
        }
    }

    fun ready() {
        writeSignal(READY)
        check(input.readUnsignedByte() == READY)
    }

    private fun writeSignal(value: Int) {
        output.writeByte(value)
        output.flush()
    }

    suspend fun pump(raw: Socket, outbox: ReceiveChannel<ByteArray>, accept: suspend (String) -> Unit) = coroutineScope {
        socket.soTimeout = (PING_MS * 3).toInt()
        val writer = launch(Dispatchers.IO) {
            try {
                while (isActive) {
                    val frame = withTimeoutOrNull(PING_MS) { outbox.receive() }
                    output.writeInt(frame?.size ?: 0)
                    if (frame != null) output.write(frame)
                    output.flush()
                }
            } finally {
                raw.close()
            }
        }
        try {
            while (isActive) {
                val count = input.readInt()
                check(count in 0..MAX_FRAME_BYTES)
                if (count > 0) accept(read(count).decodeToString(throwOnInvalidSequence = true))
            }
        } finally {
            writer.cancel()
            raw.close()
        }
    }

    private fun read(count: Int): ByteArray = ByteArray(count).also { input.readFully(it) }
}
