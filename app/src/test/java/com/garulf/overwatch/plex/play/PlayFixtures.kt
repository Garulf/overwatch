package com.garulf.overwatch.plex.play

import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexStream
import com.garulf.overwatch.plex.StreamKind

val NO_CAPS = LinkCapabilities(autoplay = false, startAt = false)
val FULL_CAPS = LinkCapabilities(autoplay = true, startAt = true)

fun plexItem(
    ratingKey: String = "7",
    kind: PlexKind = PlexKind.MOVIE,
    title: String = "Test Title",
    durationMs: Long? = 100 * 60_000L,
    viewOffsetMs: Long = 0,
    viewCount: Int = 0,
    grandparentRatingKey: String? = null,
) = PlexItem(
    ratingKey = ratingKey,
    kind = kind,
    title = title,
    titleSort = null,
    year = null,
    summary = null,
    thumb = null,
    art = null,
    durationMs = durationMs,
    addedAt = null,
    sectionKey = null,
    parentRatingKey = null,
    grandparentRatingKey = grandparentRatingKey,
    parentTitle = null,
    grandparentTitle = null,
    grandparentThumb = null,
    grandparentArt = null,
    index = null,
    parentIndex = null,
    leafCount = null,
    childCount = null,
    resolution = null,
    viewOffsetMs = viewOffsetMs,
    viewCount = viewCount,
    lastViewedAt = null,
    viewedLeafCount = null,
)

fun startedItem(minutesLeft: Long = 18) =
    plexItem(durationMs = 100 * 60_000L, viewOffsetMs = (100 - minutesLeft) * 60_000L)

fun plexDetail(item: PlexItem, vararg streams: PlexStream) =
    PlexDetail(item, partId = 1, streams = streams.toList(), versionCount = 1, onDeck = null)

fun audio(id: Long, label: String, selected: Boolean = false) = PlexStream(id, StreamKind.AUDIO, label, selected)

fun subtitle(id: Long, label: String, selected: Boolean = false) = PlexStream(id, StreamKind.SUBTITLE, label, selected)
