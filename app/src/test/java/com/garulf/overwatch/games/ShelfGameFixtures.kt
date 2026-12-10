package com.garulf.overwatch.games

import com.garulf.overwatch.gamestream.HostApp
import com.garulf.overwatch.steam.SteamGame

fun steamEntry(
    appId: Int,
    name: String = "Game $appId",
    lastPlayedAt: Long? = null,
    twoWeeksMin: Int = 0,
    foreverMin: Int = 0,
): GameEntry = GameEntry(
    key = "steam:$appId",
    title = name,
    steam = SteamGame(appId, name, foreverMin, twoWeeksMin, lastPlayedAt),
    hostApp = null,
    target = StreamTarget.None,
)

fun hostOnlyEntry(title: String): GameEntry {
    val app = HostApp("7", title, hdr = false)
    return GameEntry(hostAppKey(app), title, null, app, StreamTarget.PerGame(app))
}
