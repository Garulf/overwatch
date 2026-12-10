package com.garulf.overwatch.games

import com.garulf.overwatch.gamestream.GameHost
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamLibrary
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.steam.itemKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

fun mergeGames(steam: List<SteamGame>, hostApps: List<HostApp>): List<GameEntry> {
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
        .map { GameEntry(hostAppKey(it), it.title, null, it, StreamTarget.PerGame(it)) }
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
) {
    val steamStatus: StateFlow<SteamStatus> get() = steam.status

    fun games(profile: ProfileId): Flow<List<GameEntry>?> =
        combine(steam.games(profile), host.apps, host.state.map { it is HostState.Awake && !it.paired }.distinctUntilChanged()) { owned, apps, unpaired ->
            val usableApps = apps.takeUnless { unpaired }
            if (owned == null && usableApps == null) null
            else mergeGames(owned.orEmpty(), usableApps.orEmpty())
        }.flowOn(compute)

    fun game(key: String, profile: ProfileId): Flow<GameEntry?> =
        games(profile).map { list -> list?.firstOrNull { it.key == key } }
}
