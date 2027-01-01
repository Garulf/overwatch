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
    fun camerasStayOutOfTheMenuWithoutAccess() {
        val layout = PersonalLayout()
        assertFalse(MenuItem.CAMERAS in layout.ordered)
        assertFalse(MenuItem.CAMERAS in layout.visible)
        assertTrue(MenuItem.CAMERAS in layout.copy(cameras = true).visible)
        assertEquals(MenuItem.HOME, layout.copy(cameras = true, start = "CAMERAS").landing)
        assertFalse(MenuItem.CAMERAS in layout.copy(cameras = true, hidden = setOf("CAMERAS")).visible)
    }

    @Test
    fun liveTvStaysOutOfTheMenuWithoutPermission() {
        val saved = listOf("HOME", "LIVE_TV", "GAMES")
        assertFalse(MenuItem.LIVE_TV in PersonalLayout(menu = saved).ordered)
        val shown = PersonalLayout(menu = saved, liveTv = true)
        assertEquals(MenuItem.LIVE_TV, shown.visible[1])
        assertEquals(MenuItem.HOME, shown.copy(start = "LIVE_TV").landing)
        assertFalse("liveTv" in kotlinx.serialization.json.Json.encodeToString(shown))
    }

    @Test
    fun musicStaysOutOfTheMenuUntilItIsConnected() {
        val saved = listOf("HOME", "MUSIC", "GAMES")
        assertFalse(MenuItem.MUSIC in PersonalLayout(menu = saved).ordered)
        val shown = PersonalLayout(menu = saved, music = true)
        assertEquals(MenuItem.MUSIC, shown.visible[1])
        assertEquals(MenuItem.HOME, shown.copy(start = "MUSIC").landing)
        assertFalse("music" in kotlinx.serialization.json.Json.encodeToString(PersonalLayout(music = true)))
    }

    @Test
    fun camerasJoinAnOlderMenuAfterYouTube() {
        val saved = listOf("GAMES", "YOUTUBE", "HOME", "MOVIES", "TV_SHOWS", "APPS", "HOUSEHOLD", "SETTINGS", "POWER")
        val menu = PersonalLayout(menu = saved, cameras = true).ordered.map { it.name }
        assertEquals(listOf("GAMES", "YOUTUBE", "CAMERAS", "HOME"), menu.take(4))
        assertEquals("POWER", menu.last())
        assertEquals(saved, PersonalLayout(menu = saved).ordered.map { it.name })
    }

    @Test
    fun movingItemsSkipsCamerasOnlyWhenTheyAreHidden() {
        val hidden = PersonalLayout().move(MenuItem.APPS, -1).ordered
        assertEquals(hidden.indexOf(MenuItem.YOUTUBE), hidden.indexOf(MenuItem.APPS) + 1)
        val shown = PersonalLayout(cameras = true).move(MenuItem.APPS, -1).ordered
        assertEquals(shown.indexOf(MenuItem.CAMERAS), shown.indexOf(MenuItem.APPS) + 1)
        assertEquals(PersonalLayout(), PersonalLayout().move(MenuItem.CAMERAS, 1))
    }

    @Test
    fun movingItemsKeepsThePlaceOfHiddenCameras() {
        val moved = PersonalLayout(menu = listOf("CAMERAS", "HOME", "APPS")).move(MenuItem.APPS, -1)
        assertEquals(MenuItem.CAMERAS, moved.copy(cameras = true).ordered.first())
        assertTrue(moved.ordered.indexOf(MenuItem.APPS) < moved.ordered.indexOf(MenuItem.YOUTUBE))
    }

    @Test
    fun cameraAccessIsNeverSavedWithTheMenu() {
        val saved = kotlinx.serialization.json.Json.encodeToString(PersonalLayout(cameras = true))
        assertFalse("cameras" in saved)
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
