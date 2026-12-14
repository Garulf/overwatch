package com.garulf.overwatch.status

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.garulf.overwatch.MainActivity
import com.garulf.overwatch.OverwatchApp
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
        val result = goAsync()
        val container = (context.applicationContext as OverwatchApp).container
        CoroutineScope(Dispatchers.Main).launch {
            try {
                if (container.settingsStore.settings.first().statusBar.enabled) container.statusRuntime.syncService(true)
                WebControl.apply(context, container, rowOpen = false).join()
                if (replaced && isSystemUser(context)) {
                    reopenAfterUpdate(
                        onReplaced = container.updates::onReplaced,
                        canDrawOverlays = { Settings.canDrawOverlays(context) },
                        reopen = {
                            context.startActivity(
                                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        },
                    )
                }
            } finally {
                result.finish()
            }
        }
    }
}

internal suspend fun reopenAfterUpdate(
    onReplaced: suspend () -> Boolean,
    canDrawOverlays: () -> Boolean,
    reopen: () -> Unit,
) {
    if (onReplaced() && canDrawOverlays()) reopen()
}
