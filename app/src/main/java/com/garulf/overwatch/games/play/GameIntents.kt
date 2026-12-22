package com.garulf.overwatch.games.play

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.startedWithoutError
import com.garulf.overwatch.stream.streamIntent

const val MOONLIGHT_PACKAGE = "com.limelight"
const val STEAM_LINK_PACKAGE = "com.valvesoftware.steamlink"
private const val MOONLIGHT_TRAMPOLINE = "com.limelight.ShortcutTrampoline"

sealed interface LaunchIntent {
    data class MoonlightApp(val uuid: String, val hostName: String, val appId: String, val appName: String) : LaunchIntent
    data class OverwatchStream(val appId: String, val appName: String, val gameKey: String, val profile: ProfileId) : LaunchIntent
    data object MoonlightHome : LaunchIntent
    data object SteamLink : LaunchIntent
}

fun interface GameIntentStarter {
    fun start(intent: LaunchIntent): Boolean
}

fun interface PackageCheck {
    fun installed(packageName: String): Boolean
}

class AndroidGameIntentStarter(private val context: Context) : GameIntentStarter {
    override fun start(intent: LaunchIntent): Boolean {
        val android = when (intent) {
            is LaunchIntent.MoonlightApp -> trampoline(intent)
            is LaunchIntent.OverwatchStream -> context.streamIntent(intent)
            LaunchIntent.MoonlightHome -> launcher(MOONLIGHT_PACKAGE)
            LaunchIntent.SteamLink -> launcher(STEAM_LINK_PACKAGE)
        } ?: return false
        return startedWithoutError { context.startActivity(android) }
    }

    private fun trampoline(intent: LaunchIntent.MoonlightApp) = Intent()
        .setClassName(MOONLIGHT_PACKAGE, MOONLIGHT_TRAMPOLINE)
        .putExtra("UUID", intent.uuid)
        .putExtra("Name", intent.hostName)
        .putExtra("AppId", intent.appId)
        .putExtra("AppName", intent.appName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun launcher(packageName: String): Intent? {
        val packageManager = context.packageManager
        val intent = packageManager.getLeanbackLaunchIntentForPackage(packageName)
            ?: packageManager.getLaunchIntentForPackage(packageName)
            ?: return null
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

class AndroidPackageCheck(private val context: Context) : PackageCheck {
    override fun installed(packageName: String): Boolean =
        try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
}
