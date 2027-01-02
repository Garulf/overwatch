package com.garulf.overwatch.profile

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch

class ScreenWatch(
    private val markOff: suspend (Long) -> Unit,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
) {
    private val screenOnEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val screenOn: SharedFlow<Unit> = screenOnEvents

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onBroadcast(intent.action)
    }

    suspend fun awaitScreenOn(isInteractive: () -> Boolean) {
        screenOn.onSubscription { emit(Unit) }.first { isInteractive() }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    fun register(context: Context) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
    }

    internal fun onBroadcast(action: String?) {
        when (action) {
            Intent.ACTION_SCREEN_OFF -> scope.launch { markOff(clock()) }
            Intent.ACTION_SCREEN_ON -> screenOnEvents.tryEmit(Unit)
        }
    }
}
