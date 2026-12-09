package com.garulf.overwatch.shelf

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.profile.ProfileId
import java.time.Instant

sealed interface LaunchResult {
    data object Started : LaunchResult
    data object NotFound : LaunchResult
}

fun interface IntentStarter {
    fun start(packageName: String): Boolean
}

fun interface LaunchRecorder {
    suspend fun record(profileId: String, itemKey: String, at: Long)
}

class AppLauncher(
    private val starter: IntentStarter,
    private val recorder: LaunchRecorder,
    private val clock: () -> Instant,
) {
    suspend fun launch(app: LaunchableApp, profile: ProfileId): LaunchResult {
        if (!starter.start(app.packageName)) return LaunchResult.NotFound
        recorder.record(profile.value, app.itemKey, clock().toEpochMilli())
        return LaunchResult.Started
    }
}

class PackageManagerIntentStarter(private val context: Context) : IntentStarter {
    override fun start(packageName: String): Boolean {
        val packageManager = context.packageManager
        val intent = packageManager.getLeanbackLaunchIntentForPackage(packageName)
            ?: packageManager.getLaunchIntentForPackage(packageName)
            ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
