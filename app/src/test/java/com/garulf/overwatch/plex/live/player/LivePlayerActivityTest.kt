package com.garulf.overwatch.plex.live.player

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.plex.live.liveChannel
import com.garulf.overwatch.profile.ProfileId
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LivePlayerActivityTest {
    private val app = ApplicationProvider.getApplicationContext<OverwatchApp>()

    @After
    fun forget() {
        app.container.liveTurn = null
    }

    @Test
    fun nothingToPlayClosesIt() = assertCloses()

    @Test
    fun aPersonWithoutLiveTvCannotOpenIt() {
        val channel = liveChannel("a")
        app.container.liveTurn = LiveTurn(ProfileId("owner"), LiveList(ALL_CHANNELS, listOf(channel)), channel)
        assertCloses()
    }

    private fun assertCloses() {
        Robolectric.buildActivity(LivePlayerActivity::class.java, Intent(app, LivePlayerActivity::class.java)).use {
            assertTrue(it.create().get().isFinishing)
        }
    }
}
