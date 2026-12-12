package com.garulf.overwatch.youtube

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.garulf.overwatch.OverwatchApp
import java.util.concurrent.TimeUnit

internal fun youtubeSubscriptionsRequest(): PeriodicWorkRequest =
    PeriodicWorkRequestBuilder<YouTubeSubscriptionsWorker>(1, TimeUnit.DAYS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.HOURS)
        .build()

private const val MAX_RETRIES = 4

internal fun subscriptionsWorkResult(allSynced: Boolean, attempt: Int): ListenableWorker.Result =
    if (allSynced || attempt >= MAX_RETRIES) ListenableWorker.Result.success() else ListenableWorker.Result.retry()

class YouTubeSubscriptionsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val sync = (applicationContext as OverwatchApp).container.youtubeSubscriptionSync
        return subscriptionsWorkResult(sync.syncAll(), runAttemptCount)
    }

    companion object {
        const val UNIQUE_NAME = "youtube-subscriptions"

        fun enqueue(context: Context) {
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.KEEP, youtubeSubscriptionsRequest())
        }
    }
}
