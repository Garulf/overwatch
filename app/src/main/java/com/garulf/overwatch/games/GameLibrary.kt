package com.garulf.overwatch.games

import com.garulf.overwatch.gamestream.GameHost
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamLibrary
import com.garulf.overwatch.steam.itemKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

fun mergeGames(steam: List<SteamGame>, hostApps: List<HostApp>): List<GameEntry> {
    val uniqueApps = hostApps.distinctBy { normalizeTitle(it.title) }
    val bigPicture = uniqueApps.firstOrNull(::isBigPictureApp)
    val perGame = uniqueApps.filterNot(::isBigPictureApp).associateBy { normalizeTitle(it.title) }
    val matched = HashSet<String>()
    val steamEntries = steam.map { game ->
        val title = normalizeTitle(game.name)
        val app = perGame[title]?.also { matched += title }
        GameEntry(game.itemKey, game.name, game, app, targetFor(app, bigPicture))
    }
    val hostOnly = uniqueApps
        .filter { normalizeTitle(it.title) !in matched }
        .map { GameEntry(hostAppKey(it), it.title, null, it, StreamTarget.PerGame(it)) }
    return (steamEntries + hostOnly).sortedWith(compareBy({ normalizeTitle(it.title) }, { it.key }))
}

private fun targetFor(app: HostApp?, bigPicture: HostApp?): StreamTarget = when {
    app != null -> StreamTarget.PerGame(app)
    bigPicture != null -> StreamTarget.BigPicture(bigPicture)
    else -> StreamTarget.None
}

class GameLibrary(private val steam: SteamLibrary, private val host: GameHost) {
    fun games(profile: ProfileId): Flow<List<GameEntry>?> =
        combine(steam.games(profile), host.apps, host.state) { owned, apps, state ->
            val usableApps = apps.takeUnless { state is HostState.Awake && !state.paired }
            if (owned == null && usableApps == null) null
            else mergeGames(owned.orEmpty(), usableApps.orEmpty())
        }

    fun game(key: String, profile: ProfileId): Flow<GameEntry?> =
        games(profile).map { list -> list?.firstOrNull { it.key == key } }
}
