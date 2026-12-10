package com.garulf.overwatch.steam

const val STEAM_CDN_BASE = "https://shared.fastly.steamstatic.com/store_item_assets/"

data class SteamGame(
    val appId: Int,
    val name: String,
    val playtimeForeverMin: Int,
    val playtime2WeeksMin: Int,
    val lastPlayedAt: Long?,
)

val SteamGame.itemKey get() = "steam:$appId"

data class OwnedGames(val games: List<SteamGame>, val visible: Boolean)

data class SteamAssets(
    val appId: Int,
    val capsule: String?,
    val header: String?,
    val hero: String?,
    val logo: String?,
)

fun mergeRecent(owned: List<SteamGame>, recent: List<SteamGame>): List<SteamGame> {
    val recentById = recent.associateBy { it.appId }
    val ownedIds = owned.mapTo(HashSet()) { it.appId }
    val updated = owned.map { game ->
        recentById[game.appId]?.let { game.copy(playtime2WeeksMin = it.playtime2WeeksMin) } ?: game
    }
    return updated + recent.filter { it.appId !in ownedIds }
}
