package com.garulf.overwatch.next.home

import com.garulf.overwatch.next.live.LiveTile
import com.garulf.overwatch.next.live.times
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveHomeViewModel

private const val MINUTE_MS = 60_000L

/** Live TV as Home uses it. [watch] also gets the channels to change between, and [say] shows a short message. */
internal class HomeLive(
    val model: LiveHomeViewModel,
    val watch: (LiveChannel, List<LiveChannel>) -> Unit,
    private val say: (String) -> Unit = {},
) {
    fun toggleFavorite(tile: LiveTile) {
        say(if (tile.favorite) "Removed from favorites" else "Added to favorites")
        model.toggleFavorite(tile.channel)
    }
}

/** The channels of Home's live row at one moment. */
internal class LiveNow(private val tiles: List<LiveTile>, private val nowMs: Long, private val clockTime: (Long) -> String) {
    val entries: List<NextEntry>
        get() = if (tiles.isEmpty()) emptyList() else tiles.map { NextEntry.Live(it, nowMs, it.now?.times(clockTime)) } + NextEntry.LiveTv
}

/** The facts under the hero's title. */
internal val NextEntry.Live.facts: List<String>
    get() = listOfNotNull(tile.channel.title, times, tile.now?.let { "${(it.endMs - nowMs + MINUTE_MS - 1) / MINUTE_MS} min left" })

/** A Plex server scales its pictures, and a card's would be too small for the whole screen. */
internal val LiveTile.fullPicture: Any?
    get() = when (val picture = now?.picture) {
        is PlexArt -> picture.copy(size = PlexArtSizes.HERO)
        else -> picture
    }
