package com.garulf.overwatch.next.search

import com.garulf.overwatch.games.ui.gameBackdrop
import com.garulf.overwatch.home.AppBackdrop
import com.garulf.overwatch.home.BackdropSource
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.next.home.steamLight
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.CardRow
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.episodeLabel
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.search.SearchKind
import com.garulf.overwatch.search.SearchResult
import com.garulf.overwatch.search.key
import com.garulf.overwatch.search.kind
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.YouTubeThumb

internal data class FoundEntry(val result: SearchResult) : CardEntry {
    override val key get() = result.key
}

internal data class FoundRow(val kind: SearchKind, override val entries: List<FoundEntry>) : CardRow<FoundEntry> {
    override val key get() = kind.name
    override val heading get() = when (kind) {
        SearchKind.APP -> "Apps"
        SearchKind.MOVIE -> "Movies"
        SearchKind.SHOW -> "TV shows"
        SearchKind.EPISODE -> "Episodes"
        SearchKind.GAME -> "Games"
        SearchKind.VIDEO -> "Videos"
    }
    override val shape get() = when (kind) {
        SearchKind.MOVIE, SearchKind.SHOW -> NextShape.POSTER
        else -> NextShape.LANDSCAPE
    }
}

/** One row per kind of result. [results] come best first, so the row holding the best match leads. */
internal fun foundRows(results: List<SearchResult>): List<FoundRow> =
    results.groupBy { it.kind }.map { (kind, found) -> FoundRow(kind, found.map(::FoundEntry)) }

internal val SearchResult.subtitle: String?
    get() = when (this) {
        is SearchResult.App, is SearchResult.Game -> null
        is SearchResult.Video -> video.channelTitle ?: "YouTube"
        is SearchResult.Media -> if (kind == SearchKind.EPISODE) {
            listOfNotNull(item.grandparentTitle, item.episodeLabel).joinToString(" · ")
        } else item.year?.toString()
    }

/** What lights the room while [result] has focus. */
internal fun foundArt(result: SearchResult?, hostId: String): BackdropSource? = when (result) {
    is SearchResult.App -> AppBackdrop(result.app)
    is SearchResult.Game -> result.entry.artAppId?.let(::steamLight) ?: gameBackdrop(result.entry, hostId)
    is SearchResult.Media -> widePath(result.item)?.let { ImageBackdrop(PlexArt(it, PlexArtSizes.HERO)) }
    is SearchResult.Video -> ImageBackdrop(YouTubeThumb(result.video.videoId, ThumbKind.WIDE))
    null -> null
}
