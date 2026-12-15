package com.garulf.overwatch.games

import com.garulf.overwatch.gamestream.GameHost
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamLibrary
import com.garulf.overwatch.steam.SteamStoreInfo
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.steam.itemKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

fun mergeGames(steam: List<SteamGame>, hostApps: List<HostApp>, artMatches: Map<String, Int> = emptyMap()): List<GameEntry> {
    val uniqueApps = hostApps.distinctBy(::hostAppIdentity)
    val bigPicture = uniqueApps.firstOrNull(::isBigPictureApp)
    val perGame = uniqueApps.filterNot(::isBigPictureApp).filter { normalizeTitle(it.title).isNotEmpty() }
        .associateBy { normalizeTitle(it.title) }
    val matched = HashSet<String>()
    val steamEntries = steam.map { game ->
        val title = normalizeTitle(game.name)
        val app = perGame[title]?.also { matched += title }
        GameEntry(game.itemKey, game.name, game, app, targetFor(app, bigPicture))
    }
    val hostOnly = uniqueApps
        .filter { hostAppIdentity(it) !in matched }
        .map { GameEntry(hostAppKey(it), it.title, null, it, StreamTarget.PerGame(it), artMatches[normalizeTitle(it.title)]) }
    return (steamEntries + hostOnly)
        .map { normalizeTitle(it.title) to it }
        .sortedWith(compareBy({ it.first }, { it.second.key }))
        .map { it.second }
}

private fun targetFor(app: HostApp?, bigPicture: HostApp?): StreamTarget = when {
    app != null -> StreamTarget.PerGame(app)
    bigPicture != null -> StreamTarget.BigPicture(bigPicture)
    else -> StreamTarget.None
}

class GameLibrary(
    private val steam: SteamLibrary,
    private val host: GameHost,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    private val artMatches: ArtMatches = NoArtMatches,
    private val gridEnabled: Flow<Boolean> = flowOf(false),
    internal val lists: (ProfileId) -> Flow<GameLists> = { flowOf(GameLists()) },
) {
    fun steamStatus(profile: ProfileId): Flow<SteamStatus> = steam.status(profile)

    fun games(profile: ProfileId): Flow<List<GameEntry>?> =
        combine(allGames(profile), lists(profile).map { it.hidden }.distinctUntilChanged()) { games, hidden ->
            if (hidden.isEmpty()) games else games?.filterNot { it.key in hidden }
        }.flowOn(compute)

    internal fun allGames(profile: ProfileId): Flow<List<GameEntry>?> =
        combine(
            steam.games(profile),
            host.apps,
            host.state.map { it is HostState.Awake && !it.paired }.distinctUntilChanged(),
            artMatches.matches,
            gridEnabled,
        ) { owned, apps, unpaired, matches, useGrid ->
            val usableApps = apps.takeUnless { unpaired }
            if (owned == null && usableApps == null) null
            else mergeGames(owned.orEmpty(), usableApps.orEmpty(), matches).let { games ->
                if (!useGrid) games else games.map { game ->
                    if (game.target is StreamTarget.PerGame) game.copy(gridEnabled = true) else game
                }
            }
        }.flowOn(compute)

    /** Looks up Steam art for the host apps no owned game covers. Needs the network, so callers choose when. */
    suspend fun matchHostArt(profile: ProfileId) {
        val entries = games(profile).first() ?: return
        artMatches.resolve(entries.filter { it.steam == null && it.hostApp != null && !isBigPictureApp(it.hostApp) && !isGenericTitle(it.title) }.map { it.title })
    }

    suspend fun pinSteamApp(title: String, pin: ArtPin) = artMatches.setOverride(title, pin)

    fun storeInfo(appId: Int): Flow<SteamStoreInfo?> = steam.storeInfo(appId)

    fun tagNames(): Flow<Map<Int, String>> = steam.tagNames()

    suspend fun storeInfos(appIds: List<Int>): Map<Int, SteamStoreInfo> = steam.storeInfos(appIds)

    suspend fun refreshStoreInfo(appId: Int) = steam.refreshStoreInfo(appId)

    fun game(key: String, profile: ProfileId): Flow<GameEntry?> =
        allGames(profile).map { list -> list?.firstOrNull { it.key == key } }
}
