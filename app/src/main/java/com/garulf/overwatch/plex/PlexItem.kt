package com.garulf.overwatch.plex

enum class PlexKind(val apiType: String, val typeNumber: Int) {
    MOVIE("movie", 1),
    SHOW("show", 2),
    SEASON("season", 3),
    EPISODE("episode", 4),
}

enum class StreamKind { AUDIO, SUBTITLE }

data class PlexItem(
    val ratingKey: String,
    val kind: PlexKind,
    val title: String,
    val titleSort: String?,
    val year: Int?,
    val summary: String?,
    val thumb: String?,
    val art: String?,
    val durationMs: Long?,
    val addedAt: Long?,
    val sectionKey: String?,
    val parentRatingKey: String?,
    val grandparentRatingKey: String?,
    val parentTitle: String?,
    val grandparentTitle: String?,
    val grandparentThumb: String?,
    val grandparentArt: String?,
    val index: Int?,
    val parentIndex: Int?,
    val leafCount: Int?,
    val childCount: Int?,
    val resolution: String?,
    val viewOffsetMs: Long,
    val viewCount: Int,
    val lastViewedAt: Long?,
    val viewedLeafCount: Int?,
)

val PlexItem.itemKey get() = "plex:$ratingKey"

data class PlexStream(val id: Long, val kind: StreamKind, val label: String, val selected: Boolean)

data class PlexDetail(
    val item: PlexItem,
    val partId: Long?,
    val streams: List<PlexStream>,
    val versionCount: Int,
    val onDeck: PlexItem?,
    val clearLogo: String? = null,
    val rich: PlexRichDetail? = null,
)

data class PlexTag(val id: String?, val name: String)

data class PlexPerson(val id: String?, val name: String, val role: String?, val thumb: String?)

enum class RatingSource { IMDB, ROTTEN_TOMATOES, TMDB }

data class PlexRating(val source: RatingSource, val critic: Boolean, val value: Double)

/** The details call's extra metadata: what the page shows below and beside the summary. */
data class PlexRichDetail(
    val tagline: String? = null,
    val studio: String? = null,
    val network: String? = null,
    val contentRating: String? = null,
    val releaseDate: String? = null,
    val genres: List<String> = emptyList(),
    val collection: PlexTag? = null,
    val cast: List<PlexPerson> = emptyList(),
    val directors: List<PlexPerson> = emptyList(),
    val writers: List<PlexPerson> = emptyList(),
    val ratings: List<PlexRating> = emptyList(),
    val video: String? = null,
    val audio: String? = null,
)

data class PlexSection(val key: String, val kind: PlexKind, val title: String)

data class PlexSession(
    val userId: Long?,
    val title: String,
    val season: Int?,
    val episode: Int?,
    val viewOffsetMs: Long?,
    val durationMs: Long?,
    val player: String?,
    val paused: Boolean,
    val artPath: String?,
    val ratingKey: String? = null,
    val showKey: String? = null,
    val playerId: String? = null,
    val sessionId: String? = null,
)
