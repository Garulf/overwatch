package com.garulf.overwatch.youtube

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.profile.DEFAULT_PROFILE
import java.util.concurrent.TimeUnit

internal fun workerMaxAge(attempt: Int): Long = if (attempt == 0) 0 else YOUTUBE_MAX_AGE_MS

internal fun youtubeRefreshRequest(): PeriodicWorkRequest =
    PeriodicWorkRequestBuilder<YouTubeRefreshWorker>(3, TimeUnit.HOURS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
        .build()

class YouTubeRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repository = (applicationContext as OverwatchApp).container.youtubeRepository
        repository.refresh(DEFAULT_PROFILE, workerMaxAge(runAttemptCount))
        return if (repository.status.value is YouTubeStatus.Unreachable) Result.retry() else Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "youtube-refresh"

        fun enqueue(context: Context) {
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, youtubeRefreshRequest())
        }
    }
}
