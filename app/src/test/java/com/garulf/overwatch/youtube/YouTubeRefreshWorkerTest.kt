package com.garulf.overwatch.youtube

import androidx.work.BackoffPolicy
import androidx.work.NetworkType
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeRefreshWorkerTest {
    @Test
    fun retryUsesMaxAge() {
        assertEquals(0L, workerMaxAge(0))
        assertEquals(YOUTUBE_MAX_AGE_MS, workerMaxAge(1))
        assertEquals(YOUTUBE_MAX_AGE_MS, workerMaxAge(5))
    }

    @Test
    fun requestRunsEveryThreeHoursOnNetworkWithThirtyMinuteBackoff() {
        val spec = youtubeRefreshRequest().workSpec
        assertEquals(TimeUnit.HOURS.toMillis(3), spec.intervalDuration)
        assertEquals(NetworkType.CONNECTED, spec.constraints.requiredNetworkType)
        assertEquals(BackoffPolicy.EXPONENTIAL, spec.backoffPolicy)
        assertEquals(TimeUnit.MINUTES.toMillis(30), spec.backoffDelayDuration)
    }

    @Test
    fun uniqueNameIsStable() {
        assertEquals("youtube-refresh", YouTubeRefreshWorker.UNIQUE_NAME)
    }
}
