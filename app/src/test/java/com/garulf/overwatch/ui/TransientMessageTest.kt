package com.garulf.overwatch.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TransientMessageTest {
    @Test
    fun clearsAfterTheDuration() = runTest {
        val message = TransientMessage(this, durationMs = 1_000)
        message.show("hello")
        runCurrent()
        assertEquals("hello", message.text.value)
        advanceTimeBy(999)
        assertEquals("hello", message.text.value)
        advanceTimeBy(2)
        assertNull(message.text.value)
    }

    @Test
    fun aNewMessageRestartsTheTimer() = runTest {
        val message = TransientMessage(this, durationMs = 1_000)
        message.show("first")
        advanceTimeBy(800)
        message.show("second")
        advanceTimeBy(800)
        assertEquals("second", message.text.value)
        advanceTimeBy(300)
        assertNull(message.text.value)
    }

    @Test
    fun toastsLastFiveSecondsByDefault() = runTest {
        val message = TransientMessage(this)
        message.show("hello")
        advanceTimeBy(4_999)
        assertEquals("hello", message.text.value)
        advanceTimeBy(2)
        assertNull(message.text.value)
    }
}
