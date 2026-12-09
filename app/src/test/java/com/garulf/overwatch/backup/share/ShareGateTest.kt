package com.garulf.overwatch.backup.share

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareGateTest {
    @Test
    fun rightCodeOk() {
        assertEquals(GateResult.OK, ShareGate("123456").check("123456"))
    }

    @Test
    fun wrongCodeIsWrong() {
        assertEquals(GateResult.WRONG, ShareGate("123456").check("000000"))
    }

    @Test
    fun fiveWrongLocks() {
        val gate = ShareGate("123456")
        repeat(5) { gate.check("000000") }
        assertEquals(GateResult.LOCKED, gate.check("123456"))
    }

    @Test
    fun codeIsSixDigits() {
        assertTrue(newShareCode(Random(1)).matches(Regex("^\\d{6}$")))
    }

    @Test
    fun blankOrMalformedAttemptsAreWrongButNeverCount() {
        val gate = ShareGate("123456")
        repeat(10) {
            assertEquals(GateResult.WRONG, gate.check(""))
            assertEquals(GateResult.WRONG, gate.check("12345"))
            assertEquals(GateResult.WRONG, gate.check("abcdef"))
        }
        assertEquals(GateResult.OK, gate.check("123456"))
    }
}
