package com.garulf.overwatch.web

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.util.Log
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.backup.share.lanIpv4
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

private const val TAG = "PhoneAccess"
private const val CHANNEL = "phone_access"
private const val NOTIFICATION_ID = 42

class WebControlService : Service() {
    private val access get() = (application as OverwatchApp).container.phoneAccess
    private val connectivity get() = getSystemService(ConnectivityManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastStartId = 0

    private val networkWatch = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = access.follow(connectivity.getLinkProperties(network)?.lanIpv4())

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) =
            access.follow(linkProperties.lanIpv4())

        override fun onLost(network: Network) {
            val current = connectivity.activeNetwork?.takeIf { it != network }
            access.follow(current?.let { connectivity.getLinkProperties(it)?.lanIpv4() })
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL, "Phone access", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        startForeground(NOTIFICATION_ID, notification(access.status.value))
        scope.launch {
            access.status.collect { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(it)) }
        }
        scope.launch {
            access.runs
                .catch {
                    Log.w(TAG, "Could not read phone access settings", it)
                    emit(false)
                }
                .collect { if (!it) stopForRule() }
        }
        try {
            connectivity.registerDefaultNetworkCallback(networkWatch)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot follow network changes", e)
        }
        access.follow(lanIpv4(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        startForeground(NOTIFICATION_ID, notification(access.status.value))
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        try {
            connectivity.unregisterNetworkCallback(networkWatch)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Network callback was not registered", e)
        }
        access.release()
        super.onDestroy()
    }

    private fun stopForRule() {
        if (lastStartId == 0) stopSelf() else stopSelf(lastStartId)
    }

    private fun notification(status: PhoneAccessStatus): Notification = Notification.Builder(this, CHANNEL)
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle("Phone access is on")
        .setContentText(status.message)
        .setOngoing(true)
        .build()
}
