package com.garulf.overwatch.plex

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.profile.ProfileId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

class PlexRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as OverwatchApp).container
        val repository = container.plexRepository
        val profiles = container.settingsStore.profiles.first().map { it.id }
        val retry = refreshPlexProfiles(repository, profiles, container.profileSession.current()) { container.openPlayers.any }
        return if (retry) Result.retry() else Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "plex-refresh"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<PlexRefreshWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}

/** Stops while a player is open, because a stream needs the Wi-Fi and processor. Home refreshes when it closes. */
internal suspend fun refreshPlexProfiles(
    library: PlexLibrary,
    profiles: List<ProfileId>,
    active: ProfileId,
    playerOpen: () -> Boolean,
): Boolean {
    for (profile in profiles) {
        if (playerOpen()) return false
        if (library.status(profile).first() == PlexStatus.NotLinked) continue
        library.refreshContinue(profile, 0)
        if (library.status.value is PlexStatus.Unreachable) return true
    }
    if (playerOpen()) return false
    library.refreshLibraries(active)
    return library.status.value is PlexStatus.Unreachable
}
