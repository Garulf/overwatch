package com.garulf.overwatch.settings.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.TestMonotonicFrameClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class PageChangeTest {
    private val first = SettingsCategory.entries.first()
    private val second = SettingsCategory.entries[1]

    @Test
    fun changingPageShowsTheTargetAtRest() = runTest {
        withContext(TestMonotonicFrameClock(this)) {
            val page = PageChange(first, this)
            page.run(second, instant = false)
            assertEquals(second, page.shown)
            assertEquals(1f, page.alpha.value, 0f)
            assertEquals(0f, page.shift.value, 0f)
        }
    }

    @Test
    fun returningToTheShownPageMidExitSnapsBackToRest() = runTest {
        withContext(TestMonotonicFrameClock(this)) {
            val page = PageChange(first, this)
            val exit = launch { page.run(second, instant = false) }
            advanceTimeBy(40)
            runCurrent()
            assertTrue(page.alpha.value < 1f)
            exit.cancel()
            page.run(first, instant = false)
            assertEquals(first, page.shown)
            assertEquals(1f, page.alpha.value, 0f)
            assertEquals(0f, page.shift.value, 0f)
        }
    }

    @Test
    fun anInstantChangeShowsTheTargetAtOnce() = runTest {
        withContext(TestMonotonicFrameClock(this)) {
            val page = PageChange(first, this)
            page.run(second, instant = true)
            runCurrent()
            assertEquals(second, page.shown)
            assertEquals(1f, page.alpha.value, 0f)
        }
    }

    @Test
    fun finishCutsAChangeShortAndRestsAtTheTarget() = runTest {
        withContext(TestMonotonicFrameClock(this)) {
            val page = PageChange(first, this)
            val change = launch { page.run(second, instant = false) }
            advanceTimeBy(40)
            runCurrent()
            change.cancel()
            page.finish(second)
            runCurrent()
            assertEquals(second, page.shown)
            assertEquals(1f, page.alpha.value, 0f)
            assertEquals(0f, page.shift.value, 0f)
        }
    }
}
