package com.garulf.overwatch.plex

import com.garulf.overwatch.plex.ui.FakePlexLibrary
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class RefreshRecentForHomeTest {
    private val profile = ProfileId("owner")

    @Test
    fun forcedRefreshIgnoresTheCache() = runTest {
        val library = FakePlexLibrary()

        library.refreshRecentForHome(profile, force = true)

        assertEquals(listOf(0L), library.recentRefreshes)
    }

    @Test
    fun unforcedRefreshUsesTheRecentMaxAge() = runTest {
        val library = FakePlexLibrary()

        library.refreshRecentForHome(profile, force = false)

        assertEquals(listOf(RECENT_MAX_AGE_MS), library.recentRefreshes)
    }
}
