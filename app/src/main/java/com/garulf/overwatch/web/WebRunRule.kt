package com.garulf.overwatch.web

import android.content.Context
import android.content.Intent
import android.util.Log
import com.garulf.overwatch.AppContainer
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "PhoneAccess"

fun shouldRun(enabled: Boolean, pairedCount: Int, rowOpen: Boolean): Boolean = enabled && (pairedCount > 0 || rowOpen)

object WebControl {
    private val serial = Mutex()

    fun apply(context: Context, container: AppContainer, rowOpen: Boolean): Job {
        val access = container.phoneAccess
        access.rowOpen.value = rowOpen
        val appContext = context.applicationContext
        return container.appScope.launch { serial.withLock { sync(appContext, access) } }
    }

    private suspend fun sync(context: Context, access: PhoneAccess) {
        val run = try {
            shouldRun(access.pairings.enabled.first(), access.pairings.phones.first().size, access.rowOpen.value)
        } catch (e: IOException) {
            Log.w(TAG, "Could not read phone access settings", e)
            false
        }
        val intent = Intent(context, WebControlService::class.java)
        if (!run) {
            context.stopService(intent)
            return
        }
        try {
            context.startForegroundService(intent)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot start phone access", e)
        }
    }
}
