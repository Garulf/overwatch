package com.garulf.overwatch.plex

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.profile.DEFAULT_PROFILE
import java.util.concurrent.TimeUnit

class PlexRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repository = (applicationContext as OverwatchApp).container.plexRepository
        repository.refreshContinue(DEFAULT_PROFILE, 0)
        repository.refreshLibraries(DEFAULT_PROFILE)
        return if (repository.status.value is PlexStatus.Unreachable) Result.retry() else Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "plex-refresh"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<PlexRefreshWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
