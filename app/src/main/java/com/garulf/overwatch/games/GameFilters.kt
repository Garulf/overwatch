package com.garulf.overwatch.games

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.play.MOONLIGHT_PACKAGE
import com.garulf.overwatch.games.play.STEAM_LINK_PACKAGE
import java.util.concurrent.TimeUnit

enum class GameFilter(val label: String) {
    ALL("ALL GAMES"),
    INSTALLED("INSTALLED"),
    STREAMS("STREAMS FROM PC"),
    RECENT("PLAYED IN LAST TWO WEEKS"),
}

internal fun nativeGames(
    apps: List<LaunchableApp>?,
    prefs: List<AppPref>,
    history: List<LaunchStat>,
): List<NativeGame> {
    val hidden = prefs.filter { it.hidden }.mapTo(hashSetOf()) { it.packageName }
    val played = history.associate { it.itemKey to it.lastLaunchedAt }
    return apps.orEmpty().filter { it.isNativeGame() && it.packageName !in hidden }.map { NativeGame(it, played[it.itemKey]) }
}

/** A game that runs on the TV itself; the streaming clients are flagged as games but are not ones. */
fun LaunchableApp.isNativeGame(): Boolean = isGame && packageName != MOONLIGHT_PACKAGE && packageName != STEAM_LINK_PACKAGE

internal fun libraryGames(remote: List<GameEntry>?, native: List<NativeGame>): List<LibraryGame>? {
    if (native.isEmpty()) return remote
    return (remote.orEmpty() + native)
        .map { normalizeTitle(it.title) to it }
        .sortedWith(compareBy({ it.first }, { it.second.key }))
        .map { it.second }
}

private val LibraryGame.lastPlayed: Long?
    get() = when (this) {
        is GameEntry -> steam?.lastPlayedAt
        is NativeGame -> lastPlayedAt
    }

fun filterGames(games: List<LibraryGame>, filter: GameFilter, now: Long = System.currentTimeMillis()): List<LibraryGame> = when (filter) {
    GameFilter.ALL -> games
    GameFilter.INSTALLED -> games.filterIsInstance<NativeGame>()
    GameFilter.STREAMS -> games.filter { it is GameEntry && it.target is StreamTarget.PerGame }
    GameFilter.RECENT -> games.filter {
        when (it) {
            is GameEntry -> (it.steam?.playtime2WeeksMin ?: 0) > 0
            is NativeGame -> it.lastPlayedAt != null && it.lastPlayedAt >= now - TimeUnit.DAYS.toMillis(14)
        }
    }.sortedByDescending { it.lastPlayed ?: 0L }
}

fun filterCounts(games: List<LibraryGame>, now: Long = System.currentTimeMillis()): Map<GameFilter, Int> =
    GameFilter.entries.associateWith { filterGames(games, it, now).size }
