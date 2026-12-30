package com.garulf.overwatch.youtube.play

import com.garulf.overwatch.profile.OWNER_PROFILE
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
        assertEquals(VideoLaunch.Started, launcher(VideoStart.APP).play(video, OWNER_PROFILE))
        assertEquals(listOf(Triple(OWNER_PROFILE.value, "youtube:v0000000001", 1796864400000)), records)
    }

    @Test
    fun otherHandlerCountsAsStarted() = runTest {
        assertEquals(VideoLaunch.Started, launcher(VideoStart.OTHER_HANDLER).play(video, OWNER_PROFILE))
        assertEquals(1, records.size)
    }

    @Test
    fun noneIsNotInstalledAndRecordsNothing() = runTest {
        assertEquals(VideoLaunch.NotInstalled, launcher(VideoStart.NONE).play(video, OWNER_PROFILE))
        assertTrue(records.isEmpty())
    }

    @Test
    fun resumePassesWholeSecondsAndOnlyTracksTheYouTubeApp() = runTest {
        val sent = mutableListOf<String>()
        val events = mutableListOf<String>()
        var target = VideoStart.APP
        val launcher = VideoLauncher(
            starter = { sent += it; target },
            recorder = { _, _, _ -> },
            clock = { now },
            elapsed = { 42L },
            onYouTubeStart = { item, profile, time -> events += "${item.videoId}:${profile.value}:$time" },
            stopTracking = { events += "stop" },
        )
        launcher.play(video, OWNER_PROFILE, 75_840L)
        target = VideoStart.OTHER_HANDLER
        launcher.play(video, OWNER_PROFILE, -1L)
        target = VideoStart.NONE
        launcher.play(video, OWNER_PROFILE)
        val url = "https://www.youtube.com/watch?v=v0000000001"
        assertEquals(listOf("$url&t=75s", url, url), sent)
        assertEquals(listOf("v0000000001:${OWNER_PROFILE.value}:42", "stop"), events)
    }

    @Test
    fun onlySuccessfulFreshStartsPublishATitleWithoutResettingResumeProgress() = runTest {
        val titles = mutableListOf<YouTubeVideo>()
        var start = VideoStart.NONE
        val launcher = VideoLauncher(
            starter = { start },
            recorder = { _, _, _ -> },
            clock = { now },
            recordRecent = { profile, item, at ->
                assertEquals(OWNER_PROFILE, profile)
                assertEquals(now.toEpochMilli(), at)
                titles += item
            },
        )
        launcher.play(video, OWNER_PROFILE)
        start = VideoStart.APP
        launcher.play(video, OWNER_PROFILE, 18_000)
        assertTrue(titles.isEmpty())
        launcher.play(video, OWNER_PROFILE)
        assertEquals(listOf(video), titles)
    }

    @Test
    fun recorderFailureStillStarted() = runTest {
        assertEquals(VideoLaunch.Started, launcher(VideoStart.APP, fail = true).play(video, OWNER_PROFILE))
    }
}
