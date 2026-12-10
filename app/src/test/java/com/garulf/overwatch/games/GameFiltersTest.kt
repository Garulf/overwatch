package com.garulf.overwatch.games

import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.steam.SteamGame
import org.junit.Assert.assertEquals
import org.junit.Test

private fun steam(id: Int, name: String, recentMin: Int = 0, lastPlayed: Long? = null) =
    SteamGame(id, name, recentMin, recentMin, lastPlayed)

class GameFiltersTest {
    private val bp = HostApp("1", "Steam Big Picture", false)
    private val doom = HostApp("2", "Doom Eternal", false)
    private val games = mergeGames(
        listOf(
            steam(1, "Doom Eternal", recentMin = 30, lastPlayed = 1_000),
            steam(2, "Portal 2", recentMin = 90, lastPlayed = 5_000),
            steam(3, "Old Game"),
        ),
        listOf(bp, doom),
    )

    @Test
    fun streamsKeepsPerGameOnly() {
        val keys = filterGames(games, GameFilter.STREAMS).map { it.key }
        assertEquals(setOf("steam:1", "hostapp:steam-big-picture"), keys.toSet())
    }

    @Test
    fun recentSortedByLastPlayed() {
        assertEquals(listOf("steam:2", "steam:1"), filterGames(games, GameFilter.RECENT).map { it.key })
    }

    @Test
    fun countsMatchFilters() {
        val counts = filterCounts(games)
        assertEquals(4, counts[GameFilter.ALL])
        assertEquals(2, counts[GameFilter.STREAMS])
        assertEquals(2, counts[GameFilter.RECENT])
    }
}
