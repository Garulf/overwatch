package com.garulf.overwatch.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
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
    fun aSecondMessageWaitsForTheFirstFadeAndGap() = runTest {
        val message = TransientMessage(this, durationMs = 1_000)
        message.show("first")
        runCurrent()
        message.show("second")
        advanceTimeBy(999)
        assertEquals("first", message.text.value)
        advanceTimeBy(2)
        assertNull(message.text.value)
        advanceTimeBy(TOAST_MOTION_MS + TOAST_GAP_MS - 2)
        assertNull(message.text.value)
        advanceTimeBy(2)
        assertEquals("second", message.text.value)
        advanceTimeBy(999)
        assertEquals("second", message.text.value)
        advanceTimeBy(2)
        assertNull(message.text.value)
    }

    @Test
    fun queuedMessagesShowInOrder() = runTest {
        val message = TransientMessage(this, durationMs = 1_000)
        val shown = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            message.text.filterNotNull().collect { shown += it }
        }
        message.show("a")
        message.show("b")
        message.show("c")
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), shown)
    }

    @Test
    fun aDuplicateOfTheShowingMessageIsDropped() = runTest {
        val message = TransientMessage(this, durationMs = 1_000)
        message.show("same")
        runCurrent()
        message.show("same")
        advanceTimeBy(1_001 + TOAST_MOTION_MS + TOAST_GAP_MS + 1)
        assertNull(message.text.value)
    }

    @Test
    fun aDuplicateOfAWaitingMessageIsDropped() = runTest {
        val message = TransientMessage(this, durationMs = 1_000)
        val shown = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            message.text.filterNotNull().collect { shown += it }
        }
        message.show("first")
        message.show("second")
        message.show("second")
        advanceUntilIdle()
        assertEquals(listOf("first", "second"), shown)
    }

    @Test
    fun aMessageRaisedRightAfterOneClearsShowsAtOnce() = runTest {
        val message = TransientMessage(this, durationMs = 1_000)
        message.show("first")
        advanceTimeBy(1_001)
        assertNull(message.text.value)
        advanceTimeBy(500)
        message.show("later")
        runCurrent()
        assertEquals("later", message.text.value)
    }

    @Test
    fun anIdleQueueShowsAtOnce() = runTest {
        val message = TransientMessage(this, durationMs = 1_000)
        message.show("first")
        advanceUntilIdle()
        message.show("later")
        runCurrent()
        assertEquals("later", message.text.value)
    }

    @Test
    fun replaceSwapsTheShowingMessageAtOnce() = runTest {
        val message = TransientMessage(this, durationMs = 1_000)
        message.show("Switched to A")
        runCurrent()
        advanceTimeBy(300)
        message.replace("Switched to B")
        runCurrent()
        assertEquals("Switched to B", message.text.value)
        advanceTimeBy(999)
        assertEquals("Switched to B", message.text.value)
        advanceTimeBy(2)
        assertNull(message.text.value)
    }

    @Test
    fun replaceDropsWaitingMessages() = runTest {
        val message = TransientMessage(this, durationMs = 1_000)
        val shown = mutableListOf<String>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            message.text.filterNotNull().collect { shown += it }
        }
        message.show("first")
        runCurrent()
        message.show("waiting")
        message.replace("newest")
        advanceUntilIdle()
        assertEquals(listOf("first", "newest"), shown)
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
