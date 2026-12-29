package com.garulf.overwatch.home.themes

import com.garulf.overwatch.home.band.BandArt
import com.garulf.overwatch.home.band.BandCard
import com.garulf.overwatch.home.band.BandRow
import com.garulf.overwatch.home.band.BandTarget
import com.garulf.overwatch.home.band.ThemedRowId
import com.garulf.overwatch.home.band.newPlexCard
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.play.formatStatDuration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val HOUR_MS = 3_600_000L

/**
 * The themed movie rows of one profile. They change every hour, but never while someone is
 * [browsing] the rows below Recent. [choose] and [all] answer null when Plex can't be reached,
 * the rows from before then stay.
 */
class ThemedRows internal constructor(
    private val viewer: Flow<PlexViewer?>,
    private val builtInPlayer: Flow<Boolean>,
    private val choose: suspend (PlexViewer, ThemeRequest) -> List<ThemedRow>?,
    private val all: suspend (PlexViewer, RowSubject, List<PlexItem>) -> List<PlexItem>?,
    private val play: suspend (PlexViewer, List<PlexItem>) -> Boolean,
    private val library: suspend () -> List<PlexItem>,
    private val mayBeStreaming: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private class Loaded(val viewer: PlexViewer, val options: ThemeOptions, val hour: Long, val rows: List<ThemedRow>)

    private val loaded = MutableStateFlow<Loaded?>(null)
    private val browsing = MutableStateFlow(false)

    fun browsing(active: Boolean) {
        browsing.value = active
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun observe(options: ThemeOptions, tick: Flow<Unit>): Flow<List<BandRow>> {
        if (!options.any) return flowOf(emptyList())
        val rows = viewer.distinctUntilChanged().flatMapLatest { current ->
            if (current == null) flowOf(emptyList()) else rowsFor(current, options, tick)
        }
        return combine(rows, builtInPlayer) { themed, shuffle -> themed.map { it.toBandRow(shuffle) } }.distinctUntilChanged()
    }

    private fun rowsFor(viewer: PlexViewer, options: ThemeOptions, tick: Flow<Unit>): Flow<List<ThemedRow>> = channelFlow {
        launch { loaded.map { current(viewer, options)?.rows.orEmpty() }.distinctUntilChanged().collect { send(it) } }
        tick.collect { refresh(viewer, options) }
    }

    private fun current(viewer: PlexViewer, options: ThemeOptions): Loaded? =
        loaded.value?.takeIf { it.viewer == viewer && it.options == options }

    private suspend fun refresh(viewer: PlexViewer, options: ThemeOptions) {
        browsing.first { !it }
        val at = now()
        val hour = at / HOUR_MS
        val before = current(viewer, options)
        if (before?.hour == hour || mayBeStreaming()) return
        val request = ThemeRequest(
            options = options,
            hour = hour,
            month = Instant.ofEpochMilli(at).atZone(zone()).month,
            profile = viewer.profile.value,
            previous = before?.rows.orEmpty().mapTo(mutableSetOf()) { it.id },
            library = if (options.themes) library() else emptyList(),
        )
        val rows = choose(viewer, request) ?: return
        if (rows.isEmpty() && !before?.rows.isNullOrEmpty()) return
        browsing.first { !it }
        loaded.value = Loaded(viewer, options, hour, rows)
    }

    /** Plays everything that fits the row, not only the movies on it. False when nothing started. */
    internal suspend fun shuffle(id: ThemedRowId): Boolean {
        val source = loaded.value ?: return false
        val row = source.rows.firstOrNull { it.id == id } ?: return false
        if (viewer.first() != source.viewer) return false
        val movies = all(source.viewer, row.subject, library()).orEmpty().ifEmpty { row.movies }
        return play(source.viewer, movies)
    }
}

private fun ThemedRow.toBandRow(shuffle: Boolean): BandRow {
    val cards = movies.map {
        newPlexCard(it, formatStatDuration(it.durationMs).orEmpty()).copy(category = "MOVIE", subtitle = it.year?.toString().orEmpty())
    }
    return BandRow(id, if (shuffle) listOf(shuffleCard(id)) + cards else cards)
}

internal fun shuffleKey(id: ThemedRowId) = "shuffle:${id.key}"

private fun shuffleCard(id: ThemedRowId) = BandCard(
    key = shuffleKey(id),
    dateLabel = "",
    title = "Shuffle",
    category = "PLAY ALL",
    art = BandArt.Plex(null),
    target = BandTarget.Shuffle(id),
    subtitle = id.heading,
    summary = null,
)
