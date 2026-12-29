package com.garulf.overwatch.plex.player

import android.content.Context
import android.content.Intent
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexViewer

internal const val COMMERCIALS_COLLECTION = "Commercials"
private const val MAX_PROGRAMS = 10_000
private const val MAX_SPOTS = 1_000

internal fun List<PlexCollection>.commercials(): PlexCollection? =
    firstOrNull { it.title.equals(COMMERCIALS_COLLECTION, ignoreCase = true) }

internal class ChannelLineup(val programs: LongArray, val spots: LongArray)

/** What a channel plays: [titles] in shuffled order without the clips. Null when the clips can't be read. */
internal suspend fun PlexBrowser.lineup(
    viewer: PlexViewer,
    titles: List<PlexItem>,
    commercials: PlexCollection?,
    playSpots: Boolean,
): ChannelLineup? {
    val clips: Set<String> = if (commercials == null) emptySet()
    else contents(viewer, commercials.key)?.mapTo(linkedSetOf<String>()) { it.ratingKey } ?: return null
    val programs = titles.filter { it.kind == kind && it.ratingKey !in clips }
        .mapNotNull { it.ratingKey.toLongOrNull() }.shuffled().take(MAX_PROGRAMS)
    val spots = if (playSpots) clips.mapNotNull { it.toLongOrNull() }.take(MAX_SPOTS) else emptyList()
    return ChannelLineup(programs.toLongArray(), spots.toLongArray())
}

internal fun Context.channelIntent(lineup: ChannelLineup, viewer: PlexViewer, series: Boolean): Intent =
    plexPlayerIntent(lineup.programs.first().toString(), true, viewer.profile, viewer.server)
        .putExtra(PROGRAMS, lineup.programs)
        .putExtra(SERIES, series)
        .putExtra(SPOTS, lineup.spots)
