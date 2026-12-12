package com.garulf.overwatch.notify

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SystemNoticeBridgeTest {
    private class RecordingSink : SystemNoticeSink {
        var rows = emptyMap<String, Notice>()

        override fun replaceSystem(list: List<Notice>) {
            rows = list.associateBy { it.key }
        }

        override fun onSystemPosted(notice: Notice) {
            rows = rows + (notice.key to notice)
        }

        override fun onSystemRemoved(key: String) {
            rows = rows - key
        }
    }

    private val context = RuntimeEnvironment.getApplication()
    private val sink = RecordingSink()
    private val actions = SystemNoticeActions()
    private val listener = Any()
    private val bridge = SystemNoticeBridge(sink, actions, ownPackage = "com.garulf.overwatch", labelOf = { null })

    private fun withIntent(id: Int) = madeUpNotification(id = id) {
        setContentTitle("Made-up title $id")
        setContentIntent(PendingIntent.getActivity(context, id, Intent("com.example.OPEN_$id"), PendingIntent.FLAG_IMMUTABLE))
    }

    @Test
    fun connectPublishesActiveNotificationsUnseen() {
        val chat = withIntent(1)
        val ongoing = madeUpNotification(id = 2) { setContentTitle("Made-up ongoing").setOngoing(true) }

        bridge.onConnected(listener, canceller = {}, active = listOf(chat, ongoing))

        assertEquals(setOf(chat.key), sink.rows.keys)
        assertTrue(sink.rows.values.all { it.firstSeenAt == null })
        assertEquals(OpenResult.OPENED, actions.open(chat.key, context))
    }

    @Test
    fun disconnectClearsSystemRows() {
        val chat = withIntent(1)
        bridge.onConnected(listener, canceller = {}, active = listOf(chat))
        bridge.onPosted(withIntent(3))

        bridge.onDisconnected(listener)

        assertTrue(sink.rows.isEmpty())
        assertEquals(OpenResult.NO_ACTION, actions.open(chat.key, context))
    }

    @Test
    fun lateDisconnectFromAnOldListenerKeepsTheNewRows() {
        val newer = Any()
        bridge.onConnected(listener, canceller = {}, active = listOf(withIntent(1)))
        val chat = withIntent(2)
        bridge.onConnected(newer, canceller = {}, active = listOf(chat))

        bridge.onDisconnected(listener)

        assertEquals(setOf(chat.key), sink.rows.keys)
        assertEquals(OpenResult.OPENED, actions.open(chat.key, context))
    }

    @Test
    fun updateThatBecomesOngoingDropsTheRow() {
        bridge.onPosted(withIntent(1))

        bridge.onPosted(madeUpNotification(id = 1) { setContentTitle("Made-up title 1").setOngoing(true) })

        assertTrue(sink.rows.isEmpty())
    }

    @Test
    fun removedDropsRowAndAction() {
        val chat = withIntent(1)
        bridge.onPosted(chat)

        bridge.onRemoved(chat.key)

        assertTrue(sink.rows.isEmpty())
        assertEquals(OpenResult.NO_ACTION, actions.open(chat.key, context))
    }
}
