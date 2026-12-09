package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.plex.PlexStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class PlexPaneTextTest {
    @Test
    fun subtitleFollowsStatus() {
        assertEquals("Not signed in", plexSubtitle(PlexStatus.SignedOut, null))
        assertEquals("Connected to Test Server", plexSubtitle(PlexStatus.Ready, "Test Server"))
        assertEquals("Server unreachable", plexSubtitle(PlexStatus.Unreachable, "Test Server"))
        assertEquals("Signed out by Plex. Sign in again.", plexSubtitle(PlexStatus.NeedsSignIn, "Test Server"))
    }

    @Test
    fun loadingShowsNoSubtitle() {
        assertEquals("", plexSubtitle(PlexStatus.Loading, null))
    }

    @Test
    fun minutesRoundUpAndNeverShowZero() {
        assertEquals(15, minutesLeft(15 * 60_000L, 0))
        assertEquals(1, minutesLeft(30_000L, 0))
        assertEquals(1, minutesLeft(0, 5_000))
    }
}
