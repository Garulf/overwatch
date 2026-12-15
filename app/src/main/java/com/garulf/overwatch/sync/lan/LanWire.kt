package com.garulf.overwatch.sync.lan

import java.io.DataInputStream
import java.io.DataOutputStream
import java.math.BigInteger
import java.net.Socket
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.bouncycastle.crypto.agreement.jpake.JPAKEParticipant
import org.bouncycastle.crypto.agreement.jpake.JPAKEPrimeOrderGroups
import org.bouncycastle.crypto.agreement.jpake.JPAKERound1Payload
import org.bouncycastle.crypto.agreement.jpake.JPAKERound2Payload
import org.bouncycastle.crypto.agreement.jpake.JPAKERound3Payload

private const val PROTOCOL = 0x4f575301
private const val PAIR_PROTOCOL = 0xff
private val PAIR_GROUP = JPAKEPrimeOrderGroups.NIST_3072
private const val READY = 2
private const val PING_MS = 12_000L
private const val MAX_LABEL_BYTES = 192
internal const val MAX_FRAME_BYTES = 2 * 1024 * 1024

internal fun String.deviceLabel() = filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
    .trim().take(48).ifBlank { "TV" }

private fun participant(client: Boolean, id: String, label: ByteArray) =
    "ow-sync/v2/${if (client) "join" else "host"}/$id/${label.base64Id()}"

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

    fun prove(ownId: String, name: String, remoteId: String, client: Boolean, code: String): LanPeer {
        require(code.length == 4 && code.all { it in '0'..'9' })
        val localName = name.deviceLabel().toByteArray()
        // Older pairing handshakes expect a label length here and reject this marker.
        output.writeByte(PAIR_PROTOCOL)
        output.writeByte(localName.size)
        output.write(localName)
        output.flush()
        check(input.readUnsignedByte() == PAIR_PROTOCOL)
        val remoteName = read(input.readUnsignedByte().also { check(it in 1..MAX_LABEL_BYTES) })
        val label = remoteName.decodeToString(throwOnInvalidSequence = true).deviceLabel()

        // Derive the expected participant from TLS. Never accept an ID supplied by the peer.
        val other = participant(!client, remoteId, remoteName)
        val exchange = JPAKEParticipant(participant(client, ownId, localName), code.toCharArray(), PAIR_GROUP)
        val first = exchange.createRound1PayloadToSend()
        send(first.gx1, first.gx2, *first.knowledgeProofForX1, *first.knowledgeProofForX2)
        exchange.validateRound1PayloadReceived(JPAKERound1Payload(other, element(), element(), proof(), proof()))

        val second = exchange.createRound2PayloadToSend()
        send(second.a, *second.knowledgeProofForX2s)
        exchange.validateRound2PayloadReceived(JPAKERound2Payload(other, element(), proof()))

        val key = exchange.calculateKeyingMaterial()
        val sent = exchange.createRound3PayloadToSend(key)
        send(sent.macTag)
        val received = JPAKERound3Payload(other, number(33))
        exchange.validateRound3PayloadReceived(received, key)

        val clientTag = if (client) sent.macTag else received.macTag
        val generation = MessageDigest.getInstance("SHA-256").digest(clientTag.toByteArray()).base64Id()
        return LanPeer(remoteId, label, generation)
    }

    private fun send(vararg numbers: BigInteger) {
        for (number in numbers) {
            val bytes = number.toByteArray()
            output.writeShort(bytes.size)
            output.write(bytes)
        }
        output.flush()
    }

    private fun number(limit: Int) = BigInteger(read(input.readUnsignedShort().also { check(it in 1..limit) }))

    private fun element() = number(PAIR_GROUP.p.bitLength() / 8 + 1).also {
        check(it.signum() > 0 && it < PAIR_GROUP.p)
    }

    private fun proof() = arrayOf(
        element(),
        number(PAIR_GROUP.q.bitLength() / 8 + 1).also { check(it.signum() >= 0 && it < PAIR_GROUP.q) },
    )

    fun ready() {
        output.writeByte(READY)
        output.flush()
        check(input.readUnsignedByte() == READY)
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
