package com.garulf.overwatch.youtube

import androidx.work.BackoffPolicy
import androidx.work.NetworkType
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeSubscriptionsWorkerTest {
    @Test
    fun requestRunsDailyOnNetworkWithOneHourBackoff() {
        val spec = youtubeSubscriptionsRequest().workSpec
        assertEquals(TimeUnit.DAYS.toMillis(1), spec.intervalDuration)
        assertEquals(NetworkType.CONNECTED, spec.constraints.requiredNetworkType)
        assertEquals(BackoffPolicy.EXPONENTIAL, spec.backoffPolicy)
        assertEquals(TimeUnit.HOURS.toMillis(1), spec.backoffDelayDuration)
    }

    @Test
    fun uniqueNameIsStable() {
        assertEquals("youtube-subscriptions", YouTubeSubscriptionsWorker.UNIQUE_NAME)
    }

    @Test
    fun failuresRetryAFewTimesThenWaitForTheNextDay() {
        assertEquals(androidx.work.ListenableWorker.Result.success(), subscriptionsWorkResult(allSynced = true, attempt = 0))
        assertEquals(androidx.work.ListenableWorker.Result.retry(), subscriptionsWorkResult(allSynced = false, attempt = 0))
        assertEquals(androidx.work.ListenableWorker.Result.retry(), subscriptionsWorkResult(allSynced = false, attempt = 3))
        assertEquals(androidx.work.ListenableWorker.Result.success(), subscriptionsWorkResult(allSynced = false, attempt = 4))
    }
}
