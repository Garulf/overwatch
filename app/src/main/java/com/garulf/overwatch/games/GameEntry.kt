package com.garulf.overwatch.games

import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.steam.SteamGame

sealed interface StreamTarget {
    data class PerGame(val app: HostApp) : StreamTarget
    data class BigPicture(val app: HostApp) : StreamTarget
    data object None : StreamTarget
}

data class GameEntry(
    val key: String,
    val title: String,
    val steam: SteamGame?,
    val hostApp: HostApp?,
    val target: StreamTarget,
)

val GameEntry.targetApp: HostApp?
    get() = when (val t = target) {
        is StreamTarget.PerGame -> t.app
        is StreamTarget.BigPicture -> t.app
        StreamTarget.None -> null
    }
