package com.garulf.overwatch.profile.ui

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.shelf.IntentStarter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuestAppsTest {
    private val music = LaunchableApp("music", "Main", "Music", true)
    private val video = LaunchableApp("video", "Main", "Videos", true)
    private val game = LaunchableApp("game", "Main", "Game", true, isGame = true)
    private val installed = listOf(music, video, game)

    @Test
    fun onlySuccessfulLaunchesFromThisSessionAppearInRecent() {
        val opened = mutableListOf<String>()
        val starter = IntentStarter { opened += it; it != video.packageName }
        val guest = GuestApps(starter)
        assertTrue(guest.recent(installed).isEmpty())
        assertTrue(guest.launch(music))
        assertFalse(guest.launch(video))
        assertTrue(guest.launch(game))
        assertTrue(guest.launch(music))
        assertEquals(listOf("music", "video", "game", "music"), opened)
        assertEquals(listOf(music, game), guest.recent(installed))
        assertEquals(listOf(game), guest.recent(installed - music))
        assertTrue(GuestApps(starter).recent(installed).isEmpty())
    }
}
