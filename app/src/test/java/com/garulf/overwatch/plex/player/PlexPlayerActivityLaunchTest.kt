package com.garulf.overwatch.plex.player

import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.profile.ProfileId
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PlexPlayerActivityLaunchTest {
    @Test fun aPlayRequestOpensThePlayerWithoutCrashing() {
        val app = ApplicationProvider.getApplicationContext<OverwatchApp>()
        val intent = app.plexPlayerIntent("42", fromStart = false, ProfileId("owner"), "machine")

        Robolectric.buildActivity(PlexPlayerActivity::class.java, intent).use { it.create() }
    }

    @Test fun aResumedOfferCarriesItsPosition() {
        val app = ApplicationProvider.getApplicationContext<OverwatchApp>()
        val resumed = app.plexPlayerIntent("42", fromStart = false, ProfileId("owner"), "machine", positionMs = 60_000L)
        assertEquals(60_000L, resumed.getLongExtra("positionMs", -1L))
        val plain = app.plexPlayerIntent("42", fromStart = false, ProfileId("owner"), "machine")
        assertEquals(-1L, plain.getLongExtra("positionMs", 0L))

        Robolectric.buildActivity(PlexPlayerActivity::class.java, resumed).use { it.create() }
    }
}
