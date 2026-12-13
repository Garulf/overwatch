package com.garulf.overwatch.games

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.steam.SteamGame

sealed interface StreamTarget {
    data class PerGame(val app: HostApp) : StreamTarget
    data class BigPicture(val app: HostApp) : StreamTarget
    data object None : StreamTarget
}

sealed interface LibraryGame {
    val key: String
    val title: String
}

data class NativeGame(val app: LaunchableApp, val lastPlayedAt: Long? = null) : LibraryGame {
    override val key get() = app.itemKey
    override val title get() = app.label
}

data class GameEntry(
    override val key: String,
    override val title: String,
    val steam: SteamGame?,
    val hostApp: HostApp?,
    val target: StreamTarget,
    /** The Steam app whose store art stands for this game: the owned game, else a matched or pinned id for a host-only app. */
    val artAppId: Int? = steam?.appId,
    val gridEnabled: Boolean = false,
) : LibraryGame

val GameEntry.targetApp: HostApp?
    get() = when (val t = target) {
        is StreamTarget.PerGame -> t.app
        is StreamTarget.BigPicture -> t.app
        StreamTarget.None -> null
    }
