package com.garulf.overwatch.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.garulf.overwatch.OverwatchApp

class UpdateResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!isSystemUser(context)) return
        val container = (context.applicationContext as OverwatchApp).container
        container.updates.onInstallResult(outcomeOf(intent), intent.getBooleanExtra(EXTRA_PERSON, false))
    }
}
