package com.garulf.overwatch.next.live

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import coil3.ImageLoader
import com.garulf.overwatch.next.section.SectionInfo
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.CardPicture
import com.garulf.overwatch.next.ui.LogoTile
import com.garulf.overwatch.next.ui.NextCard
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveUiState
import com.garulf.overwatch.plex.live.Programme
import com.garulf.overwatch.plex.live.guideStart

private val CARD = DpSize(NextShape.WIDE.width, NextShape.WIDE.height)

/** A channel with what is on it at the moment. [loading] is true until its schedule is known. */
internal data class LiveTile(
    val channel: LiveChannel,
    val now: Programme?,
    val next: Programme?,
    val favorite: Boolean,
    val loading: Boolean = false,
) : CardEntry {
    override val key get() = channel.id
    val unknown get() = if (loading) LOADING_SCHEDULE else NO_SCHEDULE
}

internal fun LiveUiState.tiles(nowMs: Long): List<LiveTile>? =
    channels?.map { LiveTile(it, nowOn(it, nowMs), nextOn(it, nowMs), it.id in favorites, it.id !in schedule) }

@Composable
internal fun LiveCard(tile: LiveTile, nowMs: Long, focused: Boolean, imageLoader: ImageLoader, modifier: Modifier, fill: suspend (LiveChannel) -> Unit) {
    LaunchedEffect(tile.key, guideStart(nowMs)) { fill(tile.channel) }
    NextCard(
        shape = NextShape.WIDE,
        title = tile.now?.heading ?: tile.channel.title,
        subtitle = if (tile.now == null) tile.unknown else tile.channel.title,
        focused = focused,
        modifier = modifier,
        progress = tile.now?.progress(nowMs) ?: 0f,
        labelled = true,
    ) {
        LiveArt(tile, CARD, imageLoader)
    }
}

/** What is on, or the channel's logo while that has no picture. */
@Composable
internal fun LiveArt(tile: LiveTile, size: DpSize, imageLoader: ImageLoader) {
    val logo = tile.channel.logo
    if (tile.now?.picture == null && logo != null) {
        LogoTile(logo, size, imageLoader, Modifier.fillMaxSize())
    } else {
        CardPicture(tile.now?.picture, tile.channel.title, imageLoader)
    }
}

@Composable
internal fun LiveInfo(tile: LiveTile, imageLoader: ImageLoader) {
    val now = tile.now
    val facts = listOfNotNull(tile.channel.number, tile.channel.title.takeIf { now != null }, "Favorite".takeIf { tile.favorite })
    SectionInfo(now?.heading ?: tile.channel.title, null, facts, about(tile, rememberClockTime()), imageLoader)
}

internal fun about(tile: LiveTile, clockTime: (Long) -> String): String {
    val now = tile.now ?: return tile.unknown
    val next = tile.next?.let { "Next at ${clockTime(it.startMs)}: ${it.heading}" }
    return listOfNotNull(now.times(clockTime), now.detail, now.summary, next).joinToString("\n")
}
