package com.garulf.overwatch.notify

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SystemNoticeActionsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val cancelled = mutableListOf<String>()
    private val actions = SystemNoticeActions().apply { canceller = { cancelled += it } }

    private fun pendingActivity(action: String) =
        PendingIntent.getActivity(context, 0, Intent(action), PendingIntent.FLAG_IMMUTABLE)

    @Test
    fun openSendsIntentAndCancelsAutoCancel() {
        actions.remember("k1", pendingActivity("com.example.OPEN_CHAT"), autoCancel = true)
        actions.remember("k2", pendingActivity("com.example.OPEN_MAIL"), autoCancel = false)

        assertEquals(OpenResult.OPENED, actions.open("k1", context))
        assertEquals("com.example.OPEN_CHAT", shadowOf(context).nextStartedActivity?.action)
        assertEquals(OpenResult.OPENED, actions.open("k2", context))
        assertEquals("com.example.OPEN_MAIL", shadowOf(context).nextStartedActivity?.action)
        assertEquals(listOf("k1"), cancelled)
    }

    @Test
    fun openReturnsGoneWhenIntentCancelled() {
        val intent = pendingActivity("com.example.OPEN_CHAT")
        actions.remember("k1", intent, autoCancel = true)
        intent.cancel()

        assertEquals(OpenResult.GONE, actions.open("k1", context))
        assertNull(shadowOf(context).nextStartedActivity)
        assertEquals(emptyList<String>(), cancelled)
        assertEquals(OpenResult.NO_ACTION, actions.open("k1", context))
    }

    @Test
    @Config(sdk = [33])
    fun openOnApi33DoesNotThrow() {
        actions.remember("k1", pendingActivity("com.example.OPEN_CHAT"), autoCancel = false)

        assertEquals(OpenResult.OPENED, actions.open("k1", context))
    }

    @Test
    @Config(sdk = [34])
    fun openOnApi34DoesNotThrow() {
        actions.remember("k1", pendingActivity("com.example.OPEN_CHAT"), autoCancel = false)

        assertEquals(OpenResult.OPENED, actions.open("k1", context))
    }

    @Test
    fun openWithoutIntentHasNoAction() {
        actions.remember("k1", null, autoCancel = false)

        assertEquals(OpenResult.NO_ACTION, actions.open("k1", context))
        assertEquals(OpenResult.NO_ACTION, actions.open("unknown", context))
    }
}
