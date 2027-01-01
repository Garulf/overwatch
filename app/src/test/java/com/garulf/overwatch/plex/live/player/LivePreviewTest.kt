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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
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
    private var problem: String? = null

    private fun TestScope.preview() =
        LivePreview(ApplicationProvider.getApplicationContext(), ProfileId("owner"), this, LiveReleases(this)) { channel: LiveChannel ->
            events += "tune ${channel.key}"
            problem?.let { throw LiveFailure(it) }
            LiveStream("https://example.test/${channel.key}", OkHttpClient(), release = { events += "released ${channel.key}" })
        }

    @Test
    fun channelsPassedByAreNeverTuned() = runTest {
        val preview = preview()
        preview.show(a)
        advanceTimeBy(PREVIEW_WAIT_MS - 1)
        preview.show(b)
        advanceUntilIdle()
        assertEquals(listOf("tune b"), events)
        preview.close()
    }

    @Test
    fun theVideoShowsFromItsFirstFrameUntilTheNextChannel() = runTest {
        val preview = preview()
        preview.show(a)
        advanceUntilIdle()
        assertNull(preview.visible)
        preview.onRenderedFirstFrame()
        assertEquals(a, preview.visible)
        preview.show(b)
        assertNull(preview.visible)
        preview.onRenderedFirstFrame()
        assertNull(preview.visible)
        preview.close()
        advanceUntilIdle()
        assertEquals(listOf("tune a", "released a"), events)
    }

    @Test
    fun aTunerChannelIsLeftAlone() = runTest {
        val preview = preview()
        preview.show(a)
        advanceUntilIdle()
        preview.show(liveChannel("t", LiveOrigin.TUNER))
        advanceUntilIdle()
        assertEquals(listOf("tune a", "released a"), events)
        preview.close()
    }

    @Test
    fun aChannelThatWillNotPlayKeepsItsArtwork() = runTest {
        val preview = preview()
        preview.show(a)
        advanceUntilIdle()
        preview.onRenderedFirstFrame()
        preview.onPlayerError(PlaybackException(null, null, PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertNull(preview.visible)
        problem = "Could not reach it."
        preview.show(b)
        advanceUntilIdle()
        assertNull(preview.visible)
        assertTrue("tune b" in events)
        preview.close()
    }
}
