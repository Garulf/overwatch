package com.garulf.overwatch.update

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class UpdateTriggersTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val scope = TestScope(StandardTestDispatcher())
    private var rechecks = 0

    private fun started() = UpdateTriggers(app, scope) { rechecks++ }.also { it.start() }

    @Test fun screenOffRechecksTheGate() {
        started()
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        scope.advanceUntilIdle()
        assertEquals(1, rechecks)
    }

    @Test fun screenOnDoesNothing() {
        started()
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        scope.advanceUntilIdle()
        assertEquals(0, rechecks)
    }
}
