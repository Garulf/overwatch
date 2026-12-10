package com.garulf.overwatch.steam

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
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

class SteamRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as OverwatchApp).container
        val settings = container.settingsStore.settings.first()
        val withSteamId = settings.profiles.filter { it.id.value in settings.steamIds }.map { it.id }
        return if (refreshSteamProfiles(container.steamRepository, withSteamId)) Result.retry() else Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "steam-refresh"

        fun enqueue(context: Context) {
            val request = PeriodicWorkRequestBuilder<SteamRefreshWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
