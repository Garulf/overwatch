package com.garulf.overwatch.games

import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.steam.SteamGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun steam(id: Int, name: String) = SteamGame(id, name, 0, 0, null)
private fun app(id: String, title: String) = HostApp(id, title, false)

class MergeGamesTest {
    @Test
    fun matchedGameIsPerGame() {
        val doom = app("5", "DOOM Eternal™")
        val entry = mergeGames(listOf(steam(782330, "Doom Eternal")), listOf(doom)).single()
        assertEquals("steam:782330", entry.key)
        assertEquals("Doom Eternal", entry.title)
        assertEquals(doom, entry.hostApp)
        assertEquals(StreamTarget.PerGame(doom), entry.target)
        assertEquals(doom, entry.targetApp)
    }

    @Test
    fun unmatchedSteamGameGetsBigPicture() {
        val bp = app("1", "Steam Big Picture")
        val entry = mergeGames(listOf(steam(620, "Portal 2")), listOf(bp)).first { it.key == "steam:620" }
        assertNull(entry.hostApp)
        assertEquals(StreamTarget.BigPicture(bp), entry.target)
        assertEquals(bp, entry.targetApp)
    }

    @Test
    fun noBigPictureGivesNone() {
        val entry = mergeGames(listOf(steam(620, "Portal 2")), listOf(app("2", "Desktop"))).first { it.key == "steam:620" }
        assertEquals(StreamTarget.None, entry.target)
        assertNull(entry.targetApp)
    }

    @Test
    fun hostOnlyAppsListed() {
        val desktop = app("2", "Desktop")
        val entry = mergeGames(emptyList(), listOf(desktop)).single()
        assertEquals("hostapp:desktop", entry.key)
        assertNull(entry.steam)
        assertEquals(StreamTarget.PerGame(desktop), entry.target)
    }

    @Test
    fun bigPictureAppIsOwnTile() {
        val bp = app("1", "Steam Big Picture")
        val entry = mergeGames(emptyList(), listOf(bp)).single()
        assertEquals("hostapp:steam-big-picture", entry.key)
        assertEquals(StreamTarget.PerGame(bp), entry.target)
    }

    @Test
    fun duplicateHostTitlesFirstWins() {
        val first = app("1", "Doom Eternal")
        val second = app("2", "DOOM Eternal™")
        val entries = mergeGames(listOf(steam(782330, "Doom Eternal")), listOf(first, second))
        assertEquals(1, entries.size)
        assertEquals(first, entries.single().hostApp)
    }

    @Test
    fun sortIgnoresMarksAndCase() {
        val entries = mergeGames(
            listOf(steam(1, "zebra"), steam(2, "Éclair"), steam(3, "Apple™")),
            emptyList(),
        )
        assertEquals(listOf("Apple™", "Éclair", "zebra"), entries.map { it.title })
        assertTrue(entries.all { it.target == StreamTarget.None })
    }

    @Test
    fun emptyTitlesNeitherMatchNorCollapse() {
        val merged = mergeGames(listOf(steam(1, "™")), listOf(app("5", "™™"), app("6", "®")))
        assertEquals(setOf("steam:1", "hostapp:id-5", "hostapp:id-6"), merged.map { it.key }.toSet())
        assertEquals(StreamTarget.None, merged.first { it.key == "steam:1" }.target)
    }
}
