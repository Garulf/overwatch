package com.garulf.overwatch.youtube.play

import com.garulf.overwatch.profile.DEFAULT_PROFILE
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoLauncherTest {
    private val video = YouTubeVideo("v0000000001", ChannelId("UC0000000000000000000001"), "Test Channel One", "Title", 1796828400000)
    private val records = mutableListOf<Triple<String, String, Long>>()
    private val now = Instant.ofEpochMilli(1796864400000)

    private fun launcher(start: VideoStart, fail: Boolean = false) = VideoLauncher(
        starter = { start },
        recorder = { profile, key, at ->
            if (fail) throw IllegalStateException("db")
            records += Triple(profile, key, at)
        },
        clock = { now },
    )

    @Test
    fun startedRecordsKey() = runTest {
        assertEquals(VideoLaunch.Started, launcher(VideoStart.APP).play(video, DEFAULT_PROFILE))
        assertEquals(listOf(Triple(DEFAULT_PROFILE.value, "youtube:v0000000001", 1796864400000)), records)
    }

    @Test
    fun otherHandlerCountsAsStarted() = runTest {
        assertEquals(VideoLaunch.Started, launcher(VideoStart.OTHER_HANDLER).play(video, DEFAULT_PROFILE))
        assertEquals(1, records.size)
    }

    @Test
    fun noneIsNotInstalledAndRecordsNothing() = runTest {
        assertEquals(VideoLaunch.NotInstalled, launcher(VideoStart.NONE).play(video, DEFAULT_PROFILE))
        assertTrue(records.isEmpty())
    }

    @Test
    fun recorderFailureStillStarted() = runTest {
        assertEquals(VideoLaunch.Started, launcher(VideoStart.APP, fail = true).play(video, DEFAULT_PROFILE))
    }
}
