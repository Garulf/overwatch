package com.garulf.overwatch.next.live

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.details.DetailCard
import com.garulf.overwatch.next.details.NextDetailCard
import com.garulf.overwatch.next.player.InfoSheet
import com.garulf.overwatch.next.player.SheetText
import com.garulf.overwatch.next.player.sheetFacts
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.CardRow
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.Programme
import com.garulf.overwatch.plex.live.player.LiveSession
import com.garulf.overwatch.plex.ui.CAST
import com.garulf.overwatch.plex.ui.castCards
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

internal const val OTHER_CHANNELS = "On other channels now"
private const val NEARBY = 12

private data class InfoRow(
    override val key: String,
    override val heading: String,
    override val entries: List<CardEntry>,
    override val shape: NextShape,
) : CardRow<CardEntry>

private class LiveAbout(
    val programme: Programme?,
    val others: List<LiveChannel> = emptyList(),
    val schedule: Map<String, List<Programme>> = emptyMap(),
)

/** The channels after [watched], round the end. Every schedule can cost a request, so it is only the nearest ones. */
internal fun nearby(channels: List<LiveChannel>, watched: LiveChannel): List<LiveChannel> {
    val at = channels.indexOf(watched)
    return (channels.drop(at + 1) + channels.take(at.coerceAtLeast(0))).take(NEARBY)
}

internal fun Programme.sharesGenre(other: Programme?): Boolean = rich?.genres.orEmpty().any { it in other?.rich?.genres.orEmpty() }

/** The info sheet of what is on. In place of titles to play it has what is on [among] the other channels. */
@Composable
internal fun LiveInfoSheet(
    session: LiveSession,
    among: List<LiveChannel>,
    complete: suspend (Programme) -> Programme,
    imageLoader: ImageLoader?,
    close: () -> Unit,
    pick: (LiveChannel) -> Unit,
) {
    val loader = imageLoader ?: SingletonImageLoader.get(LocalContext.current)
    val tick by rememberMinuteTick()
    val nowMs = tick.toEpochMilli()
    val clockTime = rememberClockTime()
    val channel = session.dial.channel
    val programmes = programmesOn(session, channel, nowMs)
    val current = programmes?.firstOrNull { it.isOn(nowMs) }
    key(channel.id, programmes == null, current?.startMs) {
        val about by produceState(LiveAbout(current)) {
            if (programmes == null) return@produceState
            coroutineScope {
                val others = nearby(among, channel)
                val loading = async { session.programmes(others, nowMs) }
                val programme = current?.let { complete(it) }
                value = LiveAbout(programme)
                val schedule = loading.await()
                val alike = others.filter { schedule.onNow(it, nowMs) != null }
                    .sortedByDescending { schedule.onNow(it, nowMs)?.sharesGenre(programme) == true }
                value = LiveAbout(programme, alike, schedule)
            }
        }
        val rows = remember(about, nowMs) { infoRows(about, nowMs) }
        val text = about.programme?.let { sheetText(it, clockTime) }
            ?: SheetText(channel.title, emptyList(), emptyList(), if (programmes == null) LOADING_SCHEDULE else NO_SCHEDULE)
        InfoSheet(text, rows, close) { entry, shape, focused, modifier ->
            when (entry) {
                is DetailCard -> NextDetailCard(entry, shape, focused, onOpenPage = {}, loader, modifier)
                is LiveTile -> {
                    val tune = modifier.clickable(interactionSource = null, indication = null) { pick(entry.channel) }
                    LiveCard(entry, nowMs, focused, loader, tune, fill = {})
                }
            }
        }
    }
}

private fun Map<String, List<Programme>>.onNow(channel: LiveChannel, nowMs: Long): Programme? =
    get(channel.id).orEmpty().firstOrNull { it.isOn(nowMs) }

/** A channel stays in its row when its programme ends, so that focus is never taken away. */
private fun infoRows(about: LiveAbout, nowMs: Long): List<InfoRow> {
    val cast = castCards(about.programme?.rich?.cast.orEmpty()).map(DetailCard::Person)
    val tiles = about.others.map { LiveTile(it, about.schedule.onNow(it, nowMs), next = null, favorite = false) }
    return listOf(
        InfoRow("cast", CAST, cast, NextShape.PERSON),
        InfoRow("others", OTHER_CHANNELS, tiles, NextShape.WIDE),
    ).filter { it.entries.isNotEmpty() }
}

private fun sheetText(programme: Programme, clockTime: (Long) -> String): SheetText {
    val facts = programme.rich?.sheetFacts(movie = programme.kind == PlexKind.MOVIE).orEmpty()
    return SheetText(
        title = programme.heading,
        facts = listOfNotNull(programme.detail, programme.times(clockTime)) + facts,
        genres = programme.rich?.genres.orEmpty(),
        plot = programme.summary,
    )
}
