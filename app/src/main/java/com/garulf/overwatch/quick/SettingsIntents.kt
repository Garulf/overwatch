package com.garulf.overwatch.quick

import android.content.Context
import android.content.Intent
import android.provider.Settings

object SettingsIntents {
    fun all() = Intent(Settings.ACTION_SETTINGS)
    fun wifi() = Intent(Settings.ACTION_WIFI_SETTINGS)
    fun display() = Intent(Settings.ACTION_DISPLAY_SETTINGS)
    fun sound() = Intent(Settings.ACTION_SOUND_SETTINGS)
}

fun Context.launchSettings(intent: Intent) {
    val target = if (intent.resolveActivity(packageManager) != null) intent else SettingsIntents.all()
    startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
