package com.garulf.overwatch.quick

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"

class DeviceVolume(context: Context) {
    private val appContext = context.applicationContext
    private val audio: AudioManager? = appContext.getSystemService(AudioManager::class.java)

    val level: Flow<VolumeLevel?> = callbackFlow {
        if (audio == null || audio.isVolumeFixed) {
            send(Unit)
            return@callbackFlow
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }
        ContextCompat.registerReceiver(appContext, receiver, IntentFilter(VOLUME_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        send(Unit)
        awaitClose { appContext.unregisterReceiver(receiver) }
    }.conflate().map { read() }.distinctUntilChanged()

    fun read(): VolumeLevel? {
        val manager = audio?.takeUnless { it.isVolumeFixed } ?: return null
        val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return if (max > 0) VolumeLevel(manager.getStreamVolume(AudioManager.STREAM_MUSIC), max) else null
    }

    fun set(index: Int) {
        try {
            audio?.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        } catch (_: SecurityException) {
            Unit
        }
    }
}
