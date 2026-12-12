package com.garulf.overwatch.notify

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.Bundle

const val NOTICE_GONE_MESSAGE = "That notification can't be opened anymore."

enum class OpenResult { OPENED, GONE, NO_ACTION }

private class Action(val intent: PendingIntent, val autoCancel: Boolean)

class SystemNoticeActions {
    private val actions = mutableMapOf<String, Action>()

    @Volatile
    var canceller: ((String) -> Unit)? = null

    fun remember(key: String, intent: PendingIntent?, autoCancel: Boolean) {
        synchronized(actions) {
            if (intent == null) actions.remove(key) else actions.put(key, Action(intent, autoCancel))
        }
    }

    fun forget(key: String) {
        synchronized(actions) { actions.remove(key) }
    }

    fun forgetAll() {
        synchronized(actions) { actions.clear() }
    }

    fun open(key: String, context: Context): OpenResult {
        val action = synchronized(actions) { actions[key] } ?: return OpenResult.NO_ACTION
        try {
            action.intent.send(context, 0, null, null, null, null, backgroundStartAllowed())
        } catch (_: PendingIntent.CanceledException) {
            forget(key)
            return OpenResult.GONE
        }
        if (action.autoCancel) {
            forget(key)
            canceller?.invoke(key)
        }
        return OpenResult.OPENED
    }
}

@Suppress("DEPRECATION")
private fun backgroundStartAllowed(): Bundle? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
    return ActivityOptions.makeBasic()
        .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        .toBundle()
}
