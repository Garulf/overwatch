package com.garulf.overwatch.status

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.garulf.overwatch.MainActivity
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.update.UpdateWorker
import com.garulf.overwatch.update.isSystemUser
import com.garulf.overwatch.web.WebControl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class StatusBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val replaced = intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        val systemUser = isSystemUser(context)
        val result = goAsync()
        val container = (context.applicationContext as OverwatchApp).container
        CoroutineScope(Dispatchers.Main).launch {
            try {
                if (replaced && systemUser) {
                    reopenAfterUpdate(
                        restartRequested = container.updates::consumeRestartRequest,
                        canDrawOverlays = { Settings.canDrawOverlays(context) },
                        reopen = {
                            context.startActivity(
                                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        },
                    )
                    container.updates.finishUpdate()
                }
                if (container.settingsStore.settings.first().statusBar.enabled) container.statusRuntime.syncService(true)
                checkForUpdatesAtBoot(intent.action, systemUser) { UpdateWorker.checkNow(context, manual = false) }
                WebControl.apply(context, container, rowOpen = false).join()
            } finally {
                result.finish()
            }
        }
    }
}

internal fun checkForUpdatesAtBoot(action: String?, systemUser: Boolean, checkNow: () -> Unit) {
    if (action == Intent.ACTION_BOOT_COMPLETED && systemUser) checkNow()
}

internal suspend fun reopenAfterUpdate(
    restartRequested: suspend () -> Boolean,
    canDrawOverlays: () -> Boolean,
    reopen: () -> Unit,
) {
    if (restartRequested() && canDrawOverlays()) reopen()
}
