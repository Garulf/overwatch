package com.garulf.overwatch.ui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
class TransientQueueTest {
    private data class Item(val key: String, val text: String)

    @Test
    fun queueGenericKeepsOrderAndDropsDuplicates() = runTest {
        val queue = TransientQueue<Item>(this, durationMs = 1_000, sameAs = { a, b -> a.key == b.key })
        val shown = mutableListOf<Item>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { queue.shown.filterNotNull().collect { shown += it } }

        queue.show(Item("a", "first"))
        queue.show(Item("b", "second"))
        queue.show(Item("a", "update while showing"))
        queue.show(Item("b", "update while waiting"))
        queue.show(Item("c", "third"))
        advanceUntilIdle()

        assertEquals(listOf(Item("a", "first"), Item("b", "second"), Item("c", "third")), shown)
    }

    @Test
    fun nextItemWaitsUntilReady() = runTest {
        val ready = MutableStateFlow(false)
        val queue = TransientQueue<String>(this, durationMs = 1_000, ready = ready)

        queue.show("waiting")
        runCurrent()
        advanceTimeBy(5_000)
        assertNull(queue.shown.value)

        ready.value = true
        runCurrent()
        assertEquals("waiting", queue.shown.value)
    }
}
