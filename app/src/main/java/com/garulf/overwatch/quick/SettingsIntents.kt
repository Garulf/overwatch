package com.garulf.overwatch.quick

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

const val SETTINGS_UNAVAILABLE_MESSAGE = "Settings can't be opened on this device"

object SettingsIntents {
    fun all() = Intent(Settings.ACTION_SETTINGS)
    fun appDetails(packageName: String) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    fun wifi() = Intent(Settings.ACTION_WIFI_SETTINGS)
    fun display() = Intent(Settings.ACTION_DISPLAY_SETTINGS)
    fun sound() = Intent(Settings.ACTION_SOUND_SETTINGS)
    fun accessibility() = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    fun screensaver() = Intent(Settings.ACTION_DREAM_SETTINGS)
    fun accessories() = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
    fun pairAccessory() = Intent("com.google.android.intent.action.CONNECT_INPUT")
}

fun <T> startFirstAvailable(candidates: List<T>, start: (T) -> Unit): Boolean =
    candidates.any { candidate ->
        try {
            start(candidate)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

fun Context.launchSettings(intent: Intent): Boolean =
    startFirstAvailable(listOf(intent, SettingsIntents.all())) { startActivity(Intent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
