package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.plexItem

fun showItem(ratingKey: String = "5") = plexItem(ratingKey = ratingKey, kind = PlexKind.SHOW)

fun seasonItem(ratingKey: String, index: Int, showKey: String = "5"): PlexItem =
    plexItem(ratingKey = ratingKey, kind = PlexKind.SEASON).copy(index = index, parentRatingKey = showKey)

fun episodeItem(
    ratingKey: String,
    season: Int,
    index: Int,
    seasonKey: String = "1$season",
    showKey: String = "5",
    viewOffsetMs: Long = 0,
    viewCount: Int = 0,
    durationMs: Long = 46 * 60_000L,
    addedAt: Long? = null,
): PlexItem = plexItem(
    ratingKey = ratingKey,
    kind = PlexKind.EPISODE,
    durationMs = durationMs,
    viewOffsetMs = viewOffsetMs,
    viewCount = viewCount,
    grandparentRatingKey = showKey,
).copy(index = index, parentIndex = season, parentRatingKey = seasonKey, addedAt = addedAt)
