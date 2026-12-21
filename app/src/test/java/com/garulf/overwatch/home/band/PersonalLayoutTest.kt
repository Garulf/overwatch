package com.garulf.overwatch.home.band

import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.forDisplay
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.shell.MenuItem
import org.junit.Assert.*
import org.junit.Test

class PersonalLayoutTest {
    @Test
    fun startupAndNavigationRecoverFromHiddenOrStaleDestinations() {
        val games = PersonalLayout(start = "GAMES").move(MenuItem.GAMES, -1)
        assertEquals(MenuItem.GAMES, games.visible.first())
        assertEquals(MenuItem.GAMES, games.landing)
        val trimmed = games.copy(hidden = MenuItem.entries.map { it.name }.toSet())
        assertEquals(listOf(MenuItem.HOME, MenuItem.SETTINGS, MenuItem.POWER), trimmed.visible)
        assertEquals(MenuItem.HOME, trimmed.landing)
        assertEquals(MenuItem.HOME, games.copy(start = "unknown").landing)
    }

    @Test
    fun unwatchedStillsCannotLeakThroughFallbackArt() {
        val episode = plexItem("1", PlexKind.EPISODE).copy(thumb = "still", art = "spoiler", summary = "plot")
        val hidden = episode.forDisplay(true)
        assertNull(hidden.thumb)
        assertNull(hidden.art)
        assertNull(hidden.summary)
        assertEquals("series", episode.copy(grandparentArt = "series").forDisplay(true).thumb)
        assertSame(episode, episode.forDisplay(false))
        val watched = episode.copy(viewCount = 1)
        assertSame(watched, watched.forDisplay(true))
    }
}
