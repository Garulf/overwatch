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
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val TAG = "PhoneAccess"
private const val CHANNEL = "phone_access"
private const val NOTIFICATION_ID = 42
private const val NO_NETWORK = "Connect the TV to your home network to use Phone access."

class WebControlService : Service() {
    private val access get() = (application as OverwatchApp).container.phoneAccess
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val serverThread: ExecutorService = Executors.newSingleThreadExecutor()

    @Volatile
    private var stopping = false
    private var server: WebControlServer? = null
    private var boundIp: String? = null
    private var published: PhoneAccessAddress? = null

    private val networkWatch = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = follow()
        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = follow()
        override fun onLost(network: Network) = follow()
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL, "Phone access", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        startForeground(NOTIFICATION_ID, notification(null))
        scope.launch {
            access.runs.collect { if (!it) stopSelf() }
        }
        try {
            getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(networkWatch)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot follow network changes", e)
        }
        follow()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, notification(published))
        return START_STICKY
    }

    override fun onDestroy() {
        stopping = true
        scope.cancel()
        try {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networkWatch)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Network callback was not registered", e)
        }
        serverThread.execute(::shutDown)
        serverThread.shutdown()
        super.onDestroy()
    }

    private fun follow() {
        if (stopping) return
        val ip = lanIpv4(this)
        try {
            serverThread.execute { moveTo(ip) }
        } catch (e: RejectedExecutionException) {
            Log.d(TAG, "Network changed while stopping", e)
        }
    }

    private fun moveTo(ip: String?) {
        if (stopping || (ip == boundIp && (ip == null || server != null))) return
        server?.stop()
        server = null
        boundIp = ip
        publish(ip?.let(::bind))
    }

    private fun bind(ip: String): PhoneAccessAddress? = try {
        val fresh = access.newServer(serverScope)
        val port = fresh.start()
        server = fresh
        PhoneAccessAddress(ip, port)
    } catch (e: IOException) {
        Log.w(TAG, "Cannot open phone access on $ip", e)
        null
    }

    private fun publish(address: PhoneAccessAddress?) {
        if (stopping) return
        access.address.value = address
        published = address
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(address))
    }

    private fun shutDown() {
        server?.stop()
        server = null
        access.address.compareAndSet(published, null)
        published = null
        serverScope.cancel()
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    private fun notification(address: PhoneAccessAddress?): Notification = Notification.Builder(this, CHANNEL)
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle("Phone access is on")
        .setContentText(address?.url ?: NO_NETWORK)
        .setOngoing(true)
        .build()
}
