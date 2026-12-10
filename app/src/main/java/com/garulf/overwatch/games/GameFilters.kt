package com.garulf.overwatch.games

enum class GameFilter(val label: String) {
    ALL("ALL GAMES"),
    STREAMS("STREAMS FROM PC"),
    RECENT("PLAYED IN LAST TWO WEEKS"),
}

fun filterGames(games: List<GameEntry>, filter: GameFilter): List<GameEntry> = when (filter) {
    GameFilter.ALL -> games
    GameFilter.STREAMS -> games.filter { it.target is StreamTarget.PerGame }
    GameFilter.RECENT -> games
        .filter { (it.steam?.playtime2WeeksMin ?: 0) > 0 }
        .sortedByDescending { it.steam?.lastPlayedAt ?: 0L }
}

fun filterCounts(games: List<GameEntry>): Map<GameFilter, Int> =
    GameFilter.entries.associateWith { filterGames(games, it).size }
