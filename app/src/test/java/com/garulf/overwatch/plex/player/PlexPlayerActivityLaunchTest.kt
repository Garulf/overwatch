package com.garulf.overwatch.plex.player

import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.profile.ProfileId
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
}
