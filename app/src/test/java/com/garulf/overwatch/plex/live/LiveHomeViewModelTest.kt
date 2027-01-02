package com.garulf.overwatch.plex.live

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LiveHomeViewModelTest {
    private val channels = (1..12).map { liveChannel("$it") }
    private val tuner = liveChannel("t", LiveOrigin.TUNER)
    private val source = FakeLiveSource(
        lineup = channels,
        schedule = channels.associate {
            it.id to listOf(
                programme("Now ${it.key}", LIVE_NOON, LIVE_NOON + LIVE_HOUR),
                programme("Later ${it.key}", LIVE_NOON + LIVE_HOUR, LIVE_NOON + 2 * LIVE_HOUR),
            )
        },
    )
    private val antenna = FakeLiveSource(LiveOrigin.TUNER, listOf(tuner))
    private val sources = mutableListOf(source)
    private val allowed = MutableStateFlow(true)
    private val store = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("live_home_test", Context.MODE_PRIVATE)
    private val favorites = LiveFavorites(store, ProfileId("favorites"))
    private val history = LiveHistory(store, ProfileId("history"))
    private var now = LIVE_NOON
    private var enabled = LiveOrigin.entries.toSet()
    private val model by lazy { LiveHomeViewModel(LiveGuide(sources, enabled = { enabled }) { now }, favorites, history, allowed) { now } }

    private fun TestScope.open() {
        backgroundScope.launch { model.keepFresh() }
        runCurrent()
    }

    private val shown get() = model.state.value.channels?.map { it.key }

    @Test
    fun favoritesComeBeforeWatchedChannelsAndNothingIsShownTwice() {
        val liked = setOf(channels[5].id, channels[1].id)
        val watched = listOf(channels[9], channels[5], channels[0]).map { it.id } + "FREE:gone"
        assertEquals(listOf("2", "6", "10", "1"), homeChannels(channels, liked, watched, complete = true).map { it.key })
        assertEquals(HOME_CHANNELS, homeChannels(channels, channels.map { it.id }.toSet(), watched, complete = true).size)
    }

    @Test
    fun theFirstChannelsOnlyStandInWhenThereIsNothingElse() {
        val first = channels.take(HOME_CHANNELS)
        assertEquals(first, homeChannels(channels, emptySet(), emptyList(), complete = true))
        assertEquals(first, homeChannels(channels, setOf("FREE:gone"), emptyList(), complete = true))
        assertTrue(homeChannels(channels, setOf("TUNER:t"), emptyList(), complete = false).isEmpty())
        assertEquals(first, homeChannels(channels, emptySet(), emptyList(), complete = false))
    }

    @Test
    fun channelsArriveTogetherWithTheirProgrammes() = runTest {
        assertNull(shown)
        open()
        assertEquals(channels.take(HOME_CHANNELS).map { it.key }, shown)
        assertEquals("Now 1", model.state.value.nowOn(channels[0], now)?.title)
        assertEquals(listOf("channels null", "programmes 8"), source.calls)
    }

    @Test
    fun theNextProgrammeTakesOverWithoutARequest() = runTest {
        open()
        val asked = source.calls.size
        assertEquals("Later 1", model.state.value.nowOn(channels[0], LIVE_NOON + LIVE_HOUR)?.title)
        assertEquals(asked, source.calls.size)
    }

    @Test
    fun aNewFavoriteAndAWatchedChannelShowUpWhileItIsOpen() = runTest {
        open()
        history.watched(channels[10].id)
        runCurrent()
        assertEquals(listOf("11"), shown)
        model.toggleFavorite(channels[11])
        runCurrent()
        assertEquals(listOf("12", "11"), shown)
        assertEquals(setOf(channels[11].id), model.state.value.favorites)
    }

    @Test
    fun losingPermissionClearsIt() = runTest {
        open()
        allowed.value = false
        runCurrent()
        assertNull(shown)
        assertTrue(model.state.value.schedule.isEmpty())
    }

    @Test
    fun nothingIsAskedForWithoutPermission() = runTest {
        allowed.value = false
        open()
        assertTrue(source.calls.isEmpty())
    }

    @Test
    fun aFailureShowsNothingAndIsTriedAgain() = runTest {
        source.problem = LIVE_UNREACHABLE
        open()
        assertEquals(emptyList<String>(), shown)
        source.problem = null
        advanceTimeBy(HOME_RETRY_MS + 1)
        runCurrent()
        assertEquals(HOME_CHANNELS, shown?.size)
    }

    @Test
    fun aChannelWhoseProgrammesDidNotLoadIsTriedAgainSoon() = runTest {
        source.unanswered = setOf(channels[2].id)
        open()
        assertEquals(HOME_CHANNELS, shown?.size)
        assertNull(model.state.value.nowOn(channels[2], now))
        source.unanswered = emptySet()
        advanceTimeBy(HOME_RETRY_MS + 1)
        runCurrent()
        assertEquals("Now 3", model.state.value.nowOn(channels[2], now)?.title)
        assertEquals("programmes 1", source.calls.last())
    }

    @Test
    fun aSourceThatIsSwitchedOffGoesEvenWhileAnotherFails() = runTest {
        sources += antenna
        favorites.toggle(channels[0].id)
        favorites.toggle(tuner.id)
        open()
        enabled = setOf(LiveOrigin.TUNER)
        antenna.problem = LIVE_UNREACHABLE
        now += LINEUP_MAX_AGE_MS
        advanceTimeBy(HOME_RELOAD_MS + 1)
        runCurrent()
        assertEquals(listOf("t"), shown)
    }

    @Test
    fun aSourceThatFailsLaterKeepsItsChannels() = runTest {
        sources += antenna
        favorites.toggle(channels[0].id)
        favorites.toggle(tuner.id)
        open()
        assertEquals(setOf("1", "t"), shown?.toSet())
        source.problem = LIVE_UNREACHABLE
        now += LINEUP_MAX_AGE_MS
        advanceTimeBy(HOME_RELOAD_MS + 1)
        runCurrent()
        assertEquals(setOf("1", "t"), shown?.toSet())
        assertEquals("Now 1", model.state.value.nowOn(channels[0], LIVE_NOON)?.title)
    }
}
