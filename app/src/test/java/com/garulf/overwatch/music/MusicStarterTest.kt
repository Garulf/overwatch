package com.garulf.overwatch.music

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MusicStarterTest {
    private val library = FakeMusicLibrary()
    private val play = MusicPlay(listOf("library://album/1"))
    private val on = MusicPlayer("tv", "Den TV", available = true)
    private val off = on.copy(available = false)
    private val events = mutableListOf<String>()

    private fun start(player: MusicPlayer, openApp: Boolean = true, installed: Boolean = true, pause: () -> Unit = {}) = runBlocking {
        val starter = MusicStarter(openApp = { events += "app after ${library.played.size}"; installed }, pause = { pause() })
        starter.start(MusicSession(library, "http://10.0.0.5:8095/", player.id, openApp), player, play)
    }

    @Test
    fun startsTheMusicThenOpensTheApp() {
        start(on)
        assertEquals(listOf("tv" to play), library.played.toList())
        assertEquals(listOf("app after 1"), events)
    }

    @Test
    fun staysHereWhenAskedTo() {
        start(on, openApp = false)
        assertEquals(1, library.played.size)
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun opensTheAppFirstWhenThePlayerIsWaitingForIt() {
        library.found = listOf(off)
        var pauses = 0
        start(off) { if (++pauses == 3) library.found = listOf(on) }
        assertEquals(listOf("app after 0"), events)
        assertEquals(1, library.played.size)
    }

    @Test
    fun givesUpOnAPlayerThatStaysOffline() {
        library.found = listOf(off)
        assertThrows(MusicFailure::class.java) { start(off) }
        assertThrows(MusicFailure::class.java) { start(off, installed = false) }
        assertThrows(MusicFailure::class.java) { start(off, openApp = false) }
        assertEquals(0, library.played.size)
    }
}
