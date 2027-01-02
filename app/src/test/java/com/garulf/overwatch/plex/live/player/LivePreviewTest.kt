package com.garulf.overwatch.plex.live.player

import android.app.Application
import androidx.media3.common.PlaybackException
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveFailure
import com.garulf.overwatch.plex.live.LiveOrigin
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.LiveStream
import com.garulf.overwatch.plex.live.liveChannel
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LivePreviewTest {
    private val a = liveChannel("a")
    private val b = liveChannel("b")
    private val events = mutableListOf<String>()
    private val steps get() = events.filter { it != "report" }
    private val tuner = liveChannel("t", LiveOrigin.TUNER)
    private var problem: String? = null
    private var tuningMs = 0L

    private fun TestScope.preview() =
        LivePreview(ApplicationProvider.getApplicationContext(), ProfileId("owner"), this, LiveReleases(this)) { channel: LiveChannel ->
            events += "tune ${channel.key}"
            problem?.let { throw LiveFailure(it) }
            delay(tuningMs)
            LiveStream(
                "https://example.test/${channel.key}", OkHttpClient(),
                report = { events += "report" },
                release = { events += "released ${channel.key}" },
            )
        }

    private fun TestScope.fullScreen(opening: LiveOpening?): LiveDial {
        val screen = object : LiveScreen {
            override fun play(channel: LiveChannel, stream: LiveStream) {
                events += "play ${channel.key}"
            }

            override fun clear() = Unit
        }
        return LiveDial(LiveTurn(ProfileId("owner"), LiveList(ALL_CHANNELS, listOf(tuner)), tuner, opening), this, LiveReleases(this), screen) { channel ->
            error("${channel.key} was tuned twice")
        }
    }

    @Test
    fun channelsPassedByAreNeverTuned() = runTest {
        val preview = preview()
        preview.show(a)
        advanceTimeBy(PREVIEW_WAIT_MS - 1)
        preview.show(b)
        advanceTimeBy(PREVIEW_WAIT_MS + 1)
        assertEquals(listOf("tune b"), steps)
        preview.close()
    }

    @Test
    fun theVideoShowsFromItsFirstFrameUntilTheNextChannel() = runTest {
        val preview = preview()
        preview.show(a)
        advanceTimeBy(PREVIEW_WAIT_MS + 1)
        assertNull(preview.visible)
        preview.onRenderedFirstFrame()
        assertEquals(a, preview.visible)
        preview.show(b)
        assertNull(preview.visible)
        preview.onRenderedFirstFrame()
        assertNull(preview.visible)
        preview.close()
        advanceTimeBy(PREVIEW_WAIT_MS + 1)
        assertEquals(listOf("tune a", "released a"), steps)
    }

    @Test
    fun aTunerIsGivenBackWhenTheGuideMovesOn() = runTest {
        val preview = preview()
        preview.show(tuner)
        advanceTimeBy(PREVIEW_WAIT_MS + 1)
        assertTrue(events.isEmpty())
        advanceTimeBy(TUNER_WAIT_MS)
        assertEquals("tune t", events.first())
        preview.show(a)
        advanceTimeBy(PREVIEW_WAIT_MS + 1)
        assertEquals(listOf("tune t", "released t", "tune a"), steps)
        preview.close()
    }

    @Test
    fun aTunerIsNotHeldWhenTheGuideIsLeftOpen() = runTest {
        val preview = preview()
        preview.show(tuner)
        advanceTimeBy(TUNER_WAIT_MS + TUNER_LIMIT_MS - 1_000)
        assertTrue("report" in events)
        assertFalse("released t" in events)
        advanceTimeBy(2_000)
        assertEquals("released t", events.last())
        preview.close()
    }

    @Test
    fun theFullScreenPlayerGoesOnWithWhatIsPlaying() = runTest {
        val preview = preview()
        preview.show(tuner)
        advanceTimeBy(TUNER_WAIT_MS + 1)
        val dial = fullScreen(preview.handOver(tuner))
        preview.close()
        dial.start()
        advanceTimeBy(1_000)
        assertEquals(listOf("tune t", "play t"), steps)
        dial.close()
        advanceUntilIdle()
        assertEquals(listOf("tune t", "play t", "released t"), steps)
    }

    @Test
    fun theFullScreenPlayerGoesOnWithAChannelThatIsStillBeingTuned() = runTest {
        tuningMs = 5_000
        val preview = preview()
        preview.show(tuner)
        advanceTimeBy(TUNER_WAIT_MS + 1_000)
        val dial = fullScreen(preview.handOver(tuner))
        preview.close()
        dial.start()
        advanceUntilIdle()
        assertEquals(listOf("tune t", "play t"), events)
        dial.close()
        advanceUntilIdle()
        assertEquals("released t", events.last())
    }

    @Test
    fun leavingTheFullScreenPlayerEarlyGivesTheTunerBack() = runTest {
        tuningMs = 5_000
        val preview = preview()
        preview.show(tuner)
        advanceTimeBy(TUNER_WAIT_MS + 1_000)
        val dial = fullScreen(preview.handOver(tuner))
        dial.start()
        advanceTimeBy(1_000)
        dial.close()
        advanceUntilIdle()
        assertEquals(listOf("tune t", "released t"), events)
    }

    @Test
    fun onlyTheSameChannelIsHandedOver() = runTest {
        val preview = preview()
        preview.show(a)
        advanceTimeBy(PREVIEW_WAIT_MS + 1)
        assertNull(preview.handOver(b))
        advanceTimeBy(1_000)
        assertEquals(listOf("tune a", "released a"), steps)
    }

    @Test
    fun aChannelThatWillNotPlayKeepsItsArtwork() = runTest {
        val preview = preview()
        preview.show(a)
        advanceTimeBy(PREVIEW_WAIT_MS + 1)
        preview.onRenderedFirstFrame()
        preview.onPlayerError(PlaybackException(null, null, PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertNull(preview.visible)
        problem = "Could not reach it."
        preview.show(b)
        advanceTimeBy(PREVIEW_WAIT_MS + 1)
        assertNull(preview.visible)
        assertTrue("tune b" in events)
        preview.close()
    }
}
