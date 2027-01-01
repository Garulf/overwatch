package com.garulf.overwatch.plex.live

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveReleasesTest {
    @Test
    fun theNextOneWaitsForEverythingThatIsBeingGivenBack() = runTest {
        val releases = LiveReleases(this)
        releases.wait()
        assertEquals(0L, currentTime)
        releases.add { delay(2_000) }
        releases.add { delay(1_000) }
        releases.wait()
        assertEquals(2_000L, currentTime)
    }
}
