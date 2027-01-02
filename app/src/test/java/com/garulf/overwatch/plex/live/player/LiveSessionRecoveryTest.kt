package com.garulf.overwatch.plex.live.player

import android.app.Application
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.plex.live.FakeLiveSource
import com.garulf.overwatch.plex.live.LiveGuide
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.LiveStream
import com.garulf.overwatch.plex.live.liveChannel
import com.garulf.overwatch.power.PowerController
import com.garulf.overwatch.power.SleepTimer
import com.garulf.overwatch.profile.OWNER_PROFILE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Hands the session errors as the player would, without playing anything. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LiveSessionRecoveryTest {
    private val clock = TestCoroutineScheduler()
    private val scope = CoroutineScope(StandardTestDispatcher(clock))
    private val channels = listOf("a", "b").map { liveChannel(it) }
    private var tunes = 0
    private var conversions = 0
    private var convertible = true
    private val session = LiveSession(
        ApplicationProvider.getApplicationContext(), LiveTurn(OWNER_PROFILE, LiveList(ALL_CHANNELS, channels), channels[0]),
        LiveGuide(listOf(FakeLiveSource(lineup = channels))), scope, LiveReleases(scope),
        SleepTimer(scope, MutableStateFlow(OWNER_PROFILE), PowerController({ true }, {})), exit = {},
        tune = {
            tunes++
            LiveStream("https://example.test/live", OkHttpClient(), convert = if (convertible) ::converted else null)
        },
    )

    private fun converted(): String {
        conversions++
        return "https://example.test/converted"
    }

    @After
    fun close() = session.close()

    private fun open() {
        session.dial.start()
        clock.runCurrent()
        assertEquals(1, tunes)
    }

    private fun plays() = at(Player.STATE_READY)

    private fun at(state: Int) {
        val player = object : ForwardingPlayer(session.player) {
            override fun getPlaybackState() = state
        }
        session.onEvents(player, Player.Events(FlagSet.Builder().add(Player.EVENT_PLAYBACK_STATE_CHANGED).build()))
    }

    private fun breaks(code: Int) = session.onPlayerError(PlaybackException("broken", null, code))

    @Test
    fun aDropOutReloadsTheSameStreamAndThenTunesAgain() {
        open()
        plays()
        breaks(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        assertTrue(session.reconnecting)
        clock.advanceTimeBy(5_000)
        assertEquals(1, tunes)
        breaks(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        clock.advanceTimeBy(5_000)
        assertEquals(2, tunes)
        assertEquals(0, conversions)
        assertTrue(session.reconnecting)
        plays()
        assertFalse(session.reconnecting)
        assertNull(session.dial.failure)
    }

    @Test
    fun aStreamThatNeverPlayedIsConvertedAtOnce() {
        open()
        breaks(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
        assertEquals(1, conversions)
        assertEquals(1, tunes)
    }

    @Test
    fun aPictureThatKeepsFailingToDecodeIsConverted() {
        open()
        plays()
        breaks(PlaybackException.ERROR_CODE_DECODING_FAILED)
        assertEquals(0, conversions)
        breaks(PlaybackException.ERROR_CODE_DECODING_FAILED)
        assertEquals(1, conversions)
        assertEquals(1, tunes)
    }

    @Test
    fun aFormatThisTvCannotPlayFailsAtOnce() {
        convertible = false
        open()
        breaks(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)
        assertEquals(LIVE_UNPLAYABLE, session.dial.failure)
        assertFalse(session.reconnecting)
    }

    @Test
    fun aPausedChannelStaysPausedWhileItRecovers() {
        open()
        plays()
        session.toggle()
        assertFalse(session.player.playWhenReady)
        repeat(2) { breaks(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED) }
        clock.advanceTimeBy(5_000)
        assertEquals(2, tunes)
        assertFalse(session.player.playWhenReady)
    }

    @Test
    fun aChannelThatEndsIsTunedAgainOnce() {
        open()
        plays()
        at(Player.STATE_ENDED)
        assertNull(session.dial.failure)
        clock.advanceTimeBy(5_000)
        assertEquals(2, tunes)
        plays()
        at(Player.STATE_ENDED)
        assertEquals(LIVE_ENDED, session.dial.failure)
    }
}
