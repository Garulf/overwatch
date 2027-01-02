package com.garulf.overwatch.update

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpdatedToastTimingTest {
    @Test
    fun waitsForThePanelAndStartsOverWhenTheProfilePickerCoversHome() = runTest {
        val covered = MutableStateFlow(false)
        val waiting = backgroundScope.launch { awaitUncovered(covered) }
        advanceTimeBy(PANEL_WAKE_MS - 1)
        covered.value = true
        advanceTimeBy(PANEL_WAKE_MS * 2)
        assertFalse(waiting.isCompleted)

        covered.value = false
        advanceTimeBy(PANEL_WAKE_MS - 1)
        assertFalse(waiting.isCompleted)

        advanceTimeBy(2)
        runCurrent()
        assertTrue(waiting.isCompleted)
    }
}
