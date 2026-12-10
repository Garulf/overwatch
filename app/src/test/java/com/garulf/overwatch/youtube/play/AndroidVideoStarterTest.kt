package com.garulf.overwatch.youtube.play

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AndroidVideoStarterTest {
    private val url = "https://www.youtube.com/watch?v=v0000000001"
    private val sent = mutableListOf<Intent>()

    private fun starter(vararg failures: RuntimeException?) = AndroidVideoStarter { intent ->
        sent += intent
        failures.getOrNull(sent.size - 1)?.let { throw it }
    }

    private fun Intent.isNewTask() = flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0

    @Test
    fun appIntentPinned() {
        assertEquals(VideoStart.APP, starter(null).start(url))
        val intent = sent.single()
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(url, intent.data.toString())
        assertEquals("com.google.android.youtube.tv", intent.`package`)
        assertTrue(intent.isNewTask())
    }

    @Test
    fun fallsBackToAnyHandler() {
        assertEquals(VideoStart.OTHER_HANDLER, starter(ActivityNotFoundException(), null).start(url))
        assertEquals(2, sent.size)
        val intent = sent[1]
        assertEquals(url, intent.data.toString())
        assertNull(intent.`package`)
        assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
        assertTrue(intent.isNewTask())
    }

    @Test
    fun securityExceptionFallsBack() {
        assertEquals(VideoStart.OTHER_HANDLER, starter(SecurityException("no"), null).start(url))
    }

    @Test
    fun noneWhenNothingHandles() {
        assertEquals(VideoStart.NONE, starter(ActivityNotFoundException(), ActivityNotFoundException()).start(url))
        assertEquals(2, sent.size)
    }
}
