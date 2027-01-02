package com.garulf.overwatch.profile

import android.content.Intent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ScreenWatchTest {
    private val scope = TestScope(StandardTestDispatcher())
    private val marks = mutableListOf<Long>()

    private fun watch(now: Long = 5_000L) = ScreenWatch({ marks += it }, scope, { now })

    @Test
    fun offMarksOnce() {
        val watch = watch()
        watch.onBroadcast(Intent.ACTION_SCREEN_OFF)
        scope.advanceUntilIdle()
        assertEquals(listOf(5_000L), marks)
    }

    @Test
    fun onEmits() {
        val watch = watch()
        var emitted = 0
        scope.launch { watch.screenOn.first(); emitted++ }
        scope.runCurrent()
        watch.onBroadcast(Intent.ACTION_SCREEN_ON)
        scope.advanceUntilIdle()
        assertEquals(1, emitted)
        assertEquals(emptyList<Long>(), marks)
    }

    @Test
    fun awaitingAnUnlitScreenReturnsOnceItTurnsOn() {
        val watch = watch()
        var interactive = false
        val waiting = scope.launch { watch.awaitScreenOn { interactive } }
        scope.runCurrent()
        assertFalse(waiting.isCompleted)

        interactive = true
        watch.onBroadcast(Intent.ACTION_SCREEN_ON)
        scope.advanceUntilIdle()
        assertTrue(waiting.isCompleted)
    }

    @Test
    fun awaitingALitScreenReturnsAtOnce() {
        val waiting = scope.launch { watch().awaitScreenOn { true } }
        scope.runCurrent()
        assertTrue(waiting.isCompleted)
    }

    @Test
    fun otherActionsAreIgnored() {
        val watch = watch()
        watch.onBroadcast(null)
        watch.onBroadcast("android.intent.action.USER_PRESENT")
        scope.advanceUntilIdle()
        assertEquals(emptyList<Long>(), marks)
    }
}
