package com.garulf.overwatch.shelf

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.profile.ProfileId
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException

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
        try {
            recorder.record(profile.value, app.itemKey, clock().toEpochMilli())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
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
        return startedWithoutError { context.startActivity(intent) }
    }
}

internal fun startedWithoutError(start: () -> Unit): Boolean =
    try {
        start()
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
