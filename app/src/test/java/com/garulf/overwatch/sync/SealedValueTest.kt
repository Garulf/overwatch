package com.garulf.overwatch.sync

import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SealedValueTest {
    private val key = KeyGenerator.getInstance("AES").generateKey()
    private val codec = SealedValue("profiles") { key }

    @Test fun freshNoncePerWriteAndBoundToStore() {
        val text = "viewer ☀"
        val encrypted = codec.seal(text)
        assertEquals(text, codec.open(encrypted))
        assertFalse(encrypted.contentEquals(codec.seal(text)))
        assertTrue(runCatching { SealedValue("peers") { key }.open(encrypted) }.isFailure)
    }

    @Test fun malformedOrAlteredRecordsFailClosed() {
        val encrypted = codec.seal("data")
        encrypted[0] = (encrypted[0].toInt() xor 1).toByte()
        assertTrue(runCatching { codec.open(encrypted) }.isFailure)
        assertTrue(runCatching { codec.open(ByteArray(5)) }.isFailure)
    }
}
