package com.garulf.overwatch.sync

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncActivityTest {
    @Test fun quickSendsStayVisibleAcrossABurst() = runTest {
        val activity = SyncActivity(backgroundScope)
        assertFalse(activity.visible.value)
        activity.track { }
        advanceTimeBy(750)
        assertTrue(activity.visible.value)
        activity.track { }
        advanceTimeBy(750)
        assertTrue(activity.visible.value)
        advanceTimeBy(500)
        assertFalse(activity.visible.value)
    }

    @Test fun failedTransferDoesNotHideAnotherImportAndCancellationClearsIt() = runTest {
        val activity = SyncActivity(backgroundScope)
        val transfer = launch { activity.track { awaitCancellation() } }
        runCurrent()
        runCatching { activity.track { error("disconnected") } }
        advanceTimeBy(2_000)
        assertTrue(activity.visible.value)
        transfer.cancelAndJoin()
        advanceTimeBy(1_100)
        assertFalse(activity.visible.value)
    }
}
