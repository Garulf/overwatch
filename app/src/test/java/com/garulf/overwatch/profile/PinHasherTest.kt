package com.garulf.overwatch.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PinHasherTest {
    private val hasher = PinHasher(iterations = 10_000)
    private val fixture = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"
    private val salt22 = "AQIDBAUGBwgJCgsMDQ4PEA"
    private val hash43 = "s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"

    @Test
    fun hashFormat() {
        val hash = hasher.hash("1234")
        assertTrue(hash, Regex("^pbkdf2-sha256\\\$10000\\\$[A-Za-z0-9+/]{22}\\\$[A-Za-z0-9+/]{43}$").matches(hash))
        assertEquals(100_000, PIN_ITERATIONS)
    }

    @Test
    fun hashVerifiesItsOwnPin() {
        val hash = hasher.hash("4321")
        assertTrue(hasher.verify("4321", hash))
        assertFalse(hasher.verify("1234", hash))
    }

    @Test
    fun knownVector() {
        assertTrue(hasher.verify("1234", fixture))
        assertFalse(hasher.verify("0000", fixture))
    }

    @Test
    fun saltDiffers() {
        assertNotEquals(hasher.hash("1234"), hasher.hash("1234"))
    }

    @Test
    fun malformedNeverVerifies() {
        listOf("", "1234", "pbkdf2-sha256\$10000\$x\$y", "md5\$10000\$$salt22\$$hash43", "pbkdf2-sha256\$abc\$$salt22\$$hash43")
            .forEach { assertFalse(it, hasher.verify("1234", it)) }
    }

    @Test
    fun isPinHashBounds() {
        assertTrue(isPinHash(fixture))
        assertTrue(isPinHash("pbkdf2-sha256\$1000000\$$salt22\$$hash43"))
        assertFalse(isPinHash("pbkdf2-sha256\$9999\$$salt22\$$hash43"))
        assertFalse(isPinHash("pbkdf2-sha256\$1000001\$$salt22\$$hash43"))
        assertFalse(isPinHash("pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4P\$$hash43"))
        assertFalse(isPinHash("pbkdf2-sha256\$10000\$$salt22\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8"))
        assertFalse(isPinHash("not a hash"))
    }

    @Test
    fun needsRehashWhenIterationsDiffer() {
        assertFalse(hasher.needsRehash(fixture))
        assertTrue(PinHasher(iterations = 12_000).needsRehash(fixture))
    }

    @Test
    fun isPinAcceptsOnlyFourAsciiDigits() {
        assertTrue(isPin("0123"))
        listOf("123", "12345", "12a4", "", "\u0661\u0662\u0663\u0664").forEach { assertFalse(it, isPin(it)) }
    }

    @Test
    fun rejectsNonPin() {
        assertThrows(IllegalArgumentException::class.java) { hasher.hash("12a4") }
        assertThrows(IllegalArgumentException::class.java) { hasher.hash("12345") }
    }
}
