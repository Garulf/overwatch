package com.garulf.overwatch.steam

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

class SteamRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repository = (applicationContext as OverwatchApp).container.steamRepository
        repository.refresh(DEFAULT_PROFILE, 0)
        return if (repository.status.value is SteamStatus.Unreachable) Result.retry() else Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "steam-refresh"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<SteamRefreshWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
