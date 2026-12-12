package com.garulf.overwatch

import com.garulf.overwatch.games.play.GameIntentStarter
import com.garulf.overwatch.games.play.LaunchIntent
import com.garulf.overwatch.plex.play.UriStarter
import com.garulf.overwatch.shelf.IntentStarter
import com.garulf.overwatch.ui.sound.UiSound
import com.garulf.overwatch.youtube.play.VideoStart
import com.garulf.overwatch.youtube.play.VideoStarter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchSoundsTest {
    private val played = mutableListOf<UiSound>()
    private val posted = mutableListOf<() -> Unit>()
    private var onMain = true
    private val launches = LaunchSounds(play = { played += it }, isMainThread = { onMain }, post = { posted += it })

    @Test
    fun aStartedAppPlaysLaunchGame() {
        val starter = launches.wrap(IntentStarter { it == "pkg.ok" })
        assertTrue(starter.start("pkg.ok"))
        assertFalse(starter.start("pkg.missing"))
        assertEquals(listOf(UiSound.LAUNCH_GAME), played)
    }

    @Test
    fun gamesPlexAndVideosPlayItOnlyWhenTheyStart() {
        launches.wrap(GameIntentStarter { true }).start(LaunchIntent.MoonlightHome)
        launches.wrap(GameIntentStarter { false }).start(LaunchIntent.MoonlightHome)
        launches.wrap(UriStarter { _, _ -> true }).start("plex://x", "com.plexapp.android")
        launches.wrap(UriStarter { _, _ -> false }).start("plex://x", "com.plexapp.android")
        assertEquals(VideoStart.OTHER_HANDLER, launches.wrap(VideoStarter { VideoStart.OTHER_HANDLER }).start("u"))
        launches.wrap(VideoStarter { VideoStart.APP }).start("u")
        launches.wrap(VideoStarter { VideoStart.NONE }).start("u")
        assertEquals(List(4) { UiSound.LAUNCH_GAME }, played)
    }

    @Test
    fun aLaunchOffTheMainThreadIsPostedToIt() {
        onMain = false
        launches.wrap(IntentStarter { true }).start("pkg.ok")
        assertEquals(emptyList<UiSound>(), played)
        posted.single()()
        assertEquals(listOf(UiSound.LAUNCH_GAME), played)
    }
}
