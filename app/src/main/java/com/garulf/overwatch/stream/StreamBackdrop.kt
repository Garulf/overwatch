package com.garulf.overwatch.stream

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.gridArt
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind

/** Wide art to fill the launch screen, best first: the profile's own pick, Steam's, then SteamGridDB's. */
internal fun streamBackdrops(entry: GameEntry, custom: Map<GridKind, String>?): List<Any> = listOfNotNull(
    custom?.get(GridKind.HERO),
    entry.artAppId?.let { SteamArt(it, SteamArtKind.BACKDROP) },
    entry.gridArt(GridKind.HERO),
)
