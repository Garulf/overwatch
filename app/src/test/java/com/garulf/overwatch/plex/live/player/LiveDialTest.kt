package com.garulf.overwatch.plex.live.player

import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveFailure
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.LiveStream
import com.garulf.overwatch.plex.live.liveChannel
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveDialTest {
    private val channels = listOf("a", "b", "c").map { liveChannel(it) }
    private val turn = LiveTurn(ProfileId("owner"), LiveList(ALL_CHANNELS, channels), channels[0])
    private val events = mutableListOf<String>()
    private val http = OkHttpClient()
    private var problem: String? = null

    private val screen = object : LiveScreen {
        override fun play(channel: LiveChannel, stream: LiveStream) {
            events += "play ${channel.key}"
        }

        override fun clear() {
            events += "clear"
        }
    }

    private fun TestScope.dial() = LiveDial(turn, this, LiveReleases(this), screen) { channel ->
        events += "tune ${channel.key}"
        problem?.let { throw LiveFailure(it) }
        LiveStream("https://example.test/", http) {
            delay(1_000)
            events += "released ${channel.key}"
        }
    }

    @Test
    fun runningThroughChannelsTunesOnlyTheLastOne() = runTest {
        val dial = dial()
        dial.start()
        runCurrent()
        dial.step(1)
        advanceTimeBy(CHANNEL_WAIT_MS - 1)
        dial.step(1)
        advanceUntilIdle()
        assertEquals(listOf("tune a", "play a", "clear", "released a", "tune c", "play c"), events)
        assertEquals(channels[2], turn.channel)
    }

    @Test
    fun theListGoesRound() = runTest {
        val dial = dial()
        dial.step(-1)
        assertEquals(channels[2], dial.channel)
        dial.step(1)
        assertEquals(channels[0], dial.channel)
        dial.close()
    }

    @Test
    fun aPickedChannelIsTunedAtOnceAndTheListItCameFromIsUsedNext() = runTest {
        val dial = dial()
        dial.start()
        runCurrent()
        dial.tune(channels[2], listOf(channels[0], channels[2]))
        advanceTimeBy(1_001)
        assertEquals(listOf("tune a", "play a", "clear", "released a", "tune c", "play c"), events)
        dial.step(1)
        assertEquals(channels[0], dial.channel)
        dial.close()
    }

    @Test
    fun aHandedOverChannelIsGivenBackBeforeAPickedOneIsTuned() = runTest {
        val releases = LiveReleases(this)
        fun stream(channel: LiveChannel) = LiveStream("https://example.test/", http) { events += "released ${channel.key}" }
        val opening = LiveOpening(channels[0], releases) { channel ->
            delay(5_000)
            stream(channel)
        }
        val dial = LiveDial(LiveTurn(turn.profile, turn.list, channels[0], opening), this, releases, screen) { channel ->
            releases.wait()
            events += "tune ${channel.key}"
            stream(channel)
        }
        dial.start()
        advanceTimeBy(1_000)
        dial.tune(channels[2], channels)
        advanceUntilIdle()
        assertEquals(listOf("released a", "tune c", "play c"), events)
        dial.close()
    }

    @Test
    fun pickingTheChannelThatIsOnLeavesItPlayingButTriesABrokenOneAgain() = runTest {
        val dial = dial()
        dial.start()
        runCurrent()
        dial.tune(channels[0], channels)
        advanceUntilIdle()
        assertEquals(listOf("tune a", "play a"), events)
        dial.failed("It broke.")
        dial.tune(channels[0], channels)
        advanceUntilIdle()
        assertNull(dial.failure)
        assertEquals("play a", events.last())
        assertEquals(2, events.count { it == "tune a" })
    }

    @Test
    fun comingBackToTheSameChannelLeavesItPlaying() = runTest {
        val dial = dial()
        dial.start()
        runCurrent()
        dial.step(1)
        dial.step(-1)
        advanceUntilIdle()
        assertEquals(listOf("tune a", "play a"), events)
    }

    @Test
    fun closingGivesTheStreamBackOnce() = runTest {
        val dial = dial()
        dial.start()
        runCurrent()
        dial.step(1)
        dial.close()
        dial.close()
        dial.start()
        advanceUntilIdle()
        assertEquals(listOf("tune a", "play a", "clear", "released a"), events)
    }

    @Test
    fun aBrokenStreamIsGivenBackAndCanBeTriedAgain() = runTest {
        val dial = dial()
        dial.start()
        runCurrent()
        dial.failed("It broke.")
        assertEquals("It broke.", dial.failure)
        dial.start()
        assertNull(dial.failure)
        advanceUntilIdle()
        assertEquals(listOf("tune a", "play a", "clear", "released a", "tune a", "play a"), events)
    }

    @Test
    fun theOldChannelBreakingWhileChangingLeavesNoErrorOnTheNewOne() = runTest {
        val dial = dial()
        dial.start()
        runCurrent()
        dial.step(1)
        dial.failed("It broke.")
        advanceUntilIdle()
        assertNull(dial.failure)
        assertEquals("play b", events.last())
    }

    @Test
    fun aChannelThatWillNotTuneSaysWhyAndTheNextOneStillWorks() = runTest {
        val dial = dial()
        problem = "All tuners are in use."
        dial.start()
        runCurrent()
        assertEquals("All tuners are in use.", dial.failure)
        problem = null
        dial.step(1)
        advanceUntilIdle()
        assertNull(dial.failure)
        assertEquals(listOf("tune a", "tune b", "play b"), events)
    }
}
