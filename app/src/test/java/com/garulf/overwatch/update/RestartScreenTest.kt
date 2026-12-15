package com.garulf.overwatch.update

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RestartScreenTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var dismissed = false
    private val screen = RestartScreen(app, canShow = { true }, ensureInstalled = { true })

    @Test fun returnsAHandleOnlyWhenTheCompanionHasDrawn() = runTest {
        val showing = async(start = CoroutineStart.UNDISPATCHED) { screen.show(42) }
        assertFalse(showing.isCompleted)
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(ComponentName(RESTART_PACKAGE, "$RESTART_PACKAGE.RestartActivity"), intent.component)
        assertEquals(42, intent.getIntExtra("versionCode", -1))
        firstFrame(intent)
        requireNotNull(showing.await()).close()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(dismissed)
    }

    @Test fun aLateFrameIsDismissedAfterFallingBack() = runTest {
        assertNull(screen.show(42))
        firstFrame(shadowOf(app).nextStartedActivity)
        assertTrue(dismissed)
    }

    @Test fun neverStartsTheCompanionIfHomeLostFocusDuringProvisioning() = runTest {
        var focused = true
        val screen = RestartScreen(app, canShow = { focused }, ensureInstalled = {
            focused = false
            true
        })
        assertNull(screen.show(42))
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Suppress("DEPRECATION")
    private fun firstFrame(intent: Intent) {
        val dismiss = Messenger(Handler(Looper.getMainLooper()) {
            dismissed = true
            true
        })
        val ready = requireNotNull(intent.getParcelableExtra<Messenger>("ready"))
        ready.send(Message.obtain().apply { replyTo = dismiss })
        shadowOf(Looper.getMainLooper()).idle()
    }
}
