package com.garulf.overwatch.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.util.Log
import com.garulf.overwatch.OverwatchApp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val CHANNEL = "paired_tvs"

internal class PeerService : Service() {
    private var watcher: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val manager = requireNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Paired TVs", NotificationManager.IMPORTANCE_LOW))
        startForeground(
            79,
            Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("Overwatch · Paired TVs")
                .setContentText("Sharing with your paired TVs on this network")
                .setOngoing(true)
                .build(),
        )
        val app = (application as OverwatchApp).container
        if (!app.managedUsers.secondary) {
            app.pairedTvs.lan.start()
            watcher = app.appScope.launch {
                app.pairedTvs.lan.state.collect {
                    if (it.ownId.isNotEmpty() && it.peers.isEmpty() && !it.pairingOpen) stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onDestroy() {
        watcher?.cancel()
        super.onDestroy()
    }

    companion object {
        fun ensure(context: Context) {
            try {
                context.startForegroundService(Intent(context, PeerService::class.java))
            } catch (e: RuntimeException) {
                Log.w("PairedTVs", "Background sync unavailable (${e.javaClass.simpleName})")
            }
        }
    }
}
