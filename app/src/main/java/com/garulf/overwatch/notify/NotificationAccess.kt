package com.garulf.overwatch.notify

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class NotificationAccess(private val context: Context) {
    private val listener = ComponentName(context, OverwatchNotificationListener::class.java)
    private val _enabled = MutableStateFlow(granted())

    val enabled: StateFlow<Boolean> = _enabled
    private val _connected = MutableStateFlow(false)
    internal val connected: StateFlow<Boolean> = _connected

    internal fun listenerChanged(active: Boolean) {
        _connected.value = active
        refresh()
    }

    fun refresh() {
        _enabled.value = granted()
    }

    fun settingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun granted(): Boolean =
        context.getSystemService(NotificationManager::class.java)?.isNotificationListenerAccessGranted(listener) == true
}
