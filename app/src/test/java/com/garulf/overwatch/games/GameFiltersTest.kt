package com.garulf.overwatch.games

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.play.MOONLIGHT_PACKAGE
import com.garulf.overwatch.games.play.STEAM_LINK_PACKAGE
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
    fun hiddenFavoritesOnlyAppearInHiddenUntilRestored() {
        val local = NativeGame(LaunchableApp("doom", "Main", "Doom Eternal", true, isGame = true))
        val all = libraryGames(games, listOf(local))!!
        val lists = GameLists(favorites = setOf(local.key, "steam:1"), hidden = setOf("steam:1"))
        val counts = filterCounts(all, lists = lists)
        assertEquals(4, counts[GameFilter.ALL])
        assertEquals(1, counts[GameFilter.FAVORITES])
        assertEquals(1, counts[GameFilter.HIDDEN])
        assertEquals(1, counts[GameFilter.STREAMS])
        assertEquals(1, counts[GameFilter.RECENT])
        assertEquals(listOf(local), filterGames(all, GameFilter.FAVORITES, lists = lists))
        assertEquals(listOf("steam:1"), filterGames(all, GameFilter.HIDDEN, lists = lists).map { it.key })
        val restored = filterCounts(all, lists = lists.copy(hidden = emptySet()))
        assertEquals(2, restored[GameFilter.FAVORITES])
        assertEquals(null, restored[GameFilter.HIDDEN])
    }

    @Test
    fun localGamesUseProfileVisibilityAndExcludeStreamingClients() {
        val game = LaunchableApp("doom", "Main", "Doom Eternal", true, isGame = true)
        val apps = listOf(
            game, game.copy(packageName = "hidden"), game.copy(packageName = "app", isGame = false),
            game.copy(packageName = MOONLIGHT_PACKAGE), game.copy(packageName = STEAM_LINK_PACKAGE),
        )
        val prefs = listOf(AppPref("owner", "hidden", false, true, 0))
        val stats = listOf(LaunchStat("owner", game.itemKey, 6000L, 1))
        val native = nativeGames(apps, prefs, stats)
        assertEquals(listOf(NativeGame(game, 6000L)), native)
        val all = libraryGames(games, native)!!
        assertEquals(5, all.size)
        assertEquals(setOf("app:doom", "steam:1"), all.filter { it.title == "Doom Eternal" }.map { it.key }.toSet())
        assertEquals(native, filterGames(all, GameFilter.INSTALLED))
        assertEquals(listOf("app:doom", "steam:2", "steam:1"), filterGames(all, GameFilter.RECENT, 7000L).map { it.key })
        assertEquals(2, filterCounts(all, 7000L)[GameFilter.STREAMS])
        assertEquals(2, filterCounts(all, 15 * 86_400_000L)[GameFilter.RECENT])
        assertEquals(native, libraryGames(null, native))
        assertEquals(null, libraryGames(null, emptyList()))
    }

    @Test
    fun countsMatchFilters() {
        val counts = filterCounts(games)
        assertEquals(4, counts[GameFilter.ALL])
        assertEquals(2, counts[GameFilter.STREAMS])
        assertEquals(2, counts[GameFilter.RECENT])
    }
}
