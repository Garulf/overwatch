package com.garulf.overwatch.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class UpdateResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val outcome = outcomeOf(intent)
        val personInitiated = intent.getBooleanExtra(EXTRA_PERSON, false)
        Log.i("UpdateResultReceiver", "Install result $outcome, person initiated: $personInitiated")
    }
}
