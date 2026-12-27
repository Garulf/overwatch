package com.garulf.overwatch.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val EVENT_MS = 5_000L

class InputAgeTest {
    private val age = InputAge()

    private fun arriveAfter(micros: Long) = age.record(EVENT_MS, EVENT_MS * 1_000_000 + micros * 1_000)

    @Test
    fun `says nothing before the first input`() {
        assertNull(age.text())
    }

    @Test
    fun `shows tenths of a millisecond`() {
        repeat(90) { arriveAfter(micros = 1_240) }
        repeat(10) { arriveAfter(micros = 6_700) }
        assertEquals("Input reaches Overwatch after p50/p95: 1.2 / 6.7 ms", age.text())
    }

    @Test
    fun `everything above 25 ms counts the same`() {
        arriveAfter(micros = 90_000)
        assertEquals("Input reaches Overwatch after p50/p95: 25+ / 25+ ms", age.text())
    }
}
