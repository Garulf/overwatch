package com.garulf.overwatch.plex

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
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
        val refresh = refreshPlexProfiles(repository, profiles, container.profileSession.current()) {
            container.tvState().mayBeStreaming
        }
        container.plexRefreshPostponed = refresh == PlexRefresh.POSTPONED
        return if (refresh == PlexRefresh.UNREACHABLE) Result.retry() else Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "plex-refresh"
        const val NOW_NAME = "plex-refresh-now"

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<PlexRefreshWorker>(30, TimeUnit.MINUTES)
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun refreshNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<PlexRefreshWorker>()
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

internal enum class PlexRefresh { DONE, UNREACHABLE, POSTPONED }

/** Stops while someone may be streaming, because a stream needs the Wi-Fi and processor. */
internal suspend fun refreshPlexProfiles(
    library: PlexLibrary,
    profiles: List<ProfileId>,
    active: ProfileId,
    mayBeStreaming: () -> Boolean,
): PlexRefresh {
    for (profile in profiles) {
        if (mayBeStreaming()) return PlexRefresh.POSTPONED
        if (library.status(profile).first() == PlexStatus.NotLinked) continue
        library.refreshContinue(profile, 0)
        if (library.status.value is PlexStatus.Unreachable) return PlexRefresh.UNREACHABLE
    }
    if (mayBeStreaming()) return PlexRefresh.POSTPONED
    library.refreshLibraries(active)
    return if (library.status.value is PlexStatus.Unreachable) PlexRefresh.UNREACHABLE else PlexRefresh.DONE
}
