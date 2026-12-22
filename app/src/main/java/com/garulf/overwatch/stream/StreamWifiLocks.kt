package com.garulf.overwatch.stream

import android.net.wifi.WifiManager
import android.util.Log

private const val TAG = "StreamWifiLocks"

/** Keeps Wi-Fi out of power save while a stream runs. */
@Suppress("DEPRECATION")
class StreamWifiLocks(wifi: WifiManager) {
    private val locks = listOf(
        wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Overwatch:stream-high-perf"),
        wifi.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "Overwatch:stream-low-latency"),
    ).onEach { it.setReferenceCounted(false) }

    fun acquire() = locks.filterNot { it.isHeld }.forEach { lock ->
        try {
            lock.acquire()
        } catch (e: SecurityException) {
            Log.w(TAG, "Streaming without a Wi-Fi lock", e)
        }
    }

    fun release() = locks.filter { it.isHeld }.forEach { it.release() }
}
