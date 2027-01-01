package com.garulf.overwatch.next.live

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import coil3.ImageLoader
import com.garulf.overwatch.next.section.CardEntry
import com.garulf.overwatch.next.section.SectionInfo
import com.garulf.overwatch.next.ui.CardPicture
import com.garulf.overwatch.next.ui.NextCard
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveUiState
import com.garulf.overwatch.plex.live.Programme

/** A channel with what is on it at the moment. */
internal data class LiveTile(
    val channel: LiveChannel,
    val now: Programme?,
    val next: Programme?,
    val favorite: Boolean,
) : CardEntry {
    override val key get() = channel.id
}

internal fun LiveUiState.tiles(nowMs: Long): List<LiveTile>? =
    channels?.map { LiveTile(it, nowOn(it, nowMs), nextOn(it, nowMs), it.id in favorites) }

@Composable
internal fun LiveCard(tile: LiveTile, nowMs: Long, focused: Boolean, imageLoader: ImageLoader, modifier: Modifier) {
    NextCard(
        shape = NextShape.WIDE,
        title = tile.now?.heading ?: tile.channel.title,
        subtitle = if (tile.now == null) NO_SCHEDULE else tile.channel.title,
        focused = focused,
        modifier = modifier,
        progress = tile.now?.progress(nowMs) ?: 0f,
        labelled = true,
    ) {
        CardPicture(tile.now?.picture ?: tile.channel.logo, tile.channel.title, imageLoader)
    }
}

@Composable
internal fun LiveInfo(tile: LiveTile, imageLoader: ImageLoader) {
    val now = tile.now
    val facts = listOfNotNull(tile.channel.number, tile.channel.title.takeIf { now != null }, "Favorite".takeIf { tile.favorite })
    SectionInfo(now?.heading ?: tile.channel.title, null, facts, about(tile, rememberClockTime()), imageLoader)
}

internal fun about(tile: LiveTile, clockTime: (Long) -> String): String {
    val now = tile.now ?: return NO_SCHEDULE
    val next = tile.next?.let { "Next at ${clockTime(it.startMs)}: ${it.heading}" }
    return listOfNotNull(now.times(clockTime), now.detail, now.summary, next).joinToString("\n")
}
