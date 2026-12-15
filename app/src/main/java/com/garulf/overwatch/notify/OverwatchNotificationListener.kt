package com.garulf.overwatch.notify

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.garulf.overwatch.OverwatchApp

private const val TAG = "NotificationListener"

interface SystemNoticeSink {
    fun replaceSystem(list: List<Notice>)
    fun onSystemPosted(notice: Notice)
    fun onSystemRemoved(key: String)
}

class SystemNoticeBridge(
    private val sink: SystemNoticeSink,
    private val actions: SystemNoticeActions,
    private val ownPackage: String,
    private val labelOf: (String) -> String?,
) {
    private var owner: Any? = null

    fun onConnected(owner: Any, canceller: (String) -> Unit, active: List<StatusBarNotification>) {
        synchronized(this) {
            this.owner = owner
            actions.canceller = canceller
        }
        actions.forgetAll()
        sink.replaceSystem(active.mapNotNull(::track))
    }

    fun onPosted(sbn: StatusBarNotification) {
        val notice = track(sbn)
        if (notice == null) onRemoved(sbn.key) else sink.onSystemPosted(notice)
    }

    fun onRemoved(key: String) {
        actions.forget(key)
        sink.onSystemRemoved(key)
    }

    fun onDisconnected(owner: Any) {
        synchronized(this) {
            if (this.owner !== owner) return
            this.owner = null
            actions.canceller = null
        }
        actions.forgetAll()
        sink.replaceSystem(emptyList())
    }

    private fun track(sbn: StatusBarNotification): Notice? {
        val notice = sbn.toNoticeOrNull(ownPackage, labelOf) ?: return null
        val autoCancel = sbn.notification.flags and Notification.FLAG_AUTO_CANCEL != 0
        actions.remember(notice.key, sbn.notification.contentIntent, autoCancel)
        return notice
    }
}

class OverwatchNotificationListener : NotificationListenerService() {
    private val container get() = (applicationContext as OverwatchApp).container

    override fun onListenerConnected() {
        container.notificationAccess.listenerChanged(true)
        val active = try {
            activeNotifications.orEmpty().toList()
        } catch (e: SecurityException) {
            Log.w(TAG, "Active notifications unavailable (${e.javaClass.simpleName})")
            emptyList()
        }
        container.systemNoticeBridge.onConnected(this, ::cancelNotification, active)
    }

    override fun onListenerDisconnected() {
        container.systemNoticeBridge.onDisconnected(this)
        container.notificationAccess.listenerChanged(false)
    }

    override fun onDestroy() {
        container.systemNoticeBridge.onDisconnected(this)
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        container.systemNoticeBridge.onPosted(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        container.systemNoticeBridge.onRemoved(sbn.key)
    }
}
