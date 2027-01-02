package com.garulf.overwatch.plex.live

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexLibrary
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.player.richOf
import com.garulf.overwatch.profile.ProfileId
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val COMPLETE_LIMIT_MS = 4_000L
private const val YEAR_LENGTH = 4

private val Programme.libraryKind: PlexKind?
    get() = if (show != null) PlexKind.SHOW else kind.takeIf { it == PlexKind.MOVIE }

/** The one of [titles] this programme is, or belongs to. Null unless only one fits, because names are used twice. */
internal fun Programme.matchIn(titles: List<PlexItem>): PlexItem? {
    val wanted = libraryKind ?: return null
    val named = titles.filter { it.kind == wanted && it.title.equals(show ?: title, ignoreCase = true) }
    val aired = rich?.releaseDate?.take(YEAR_LENGTH)?.toIntOrNull()
    val fitting = if (wanted == PlexKind.SHOW) {
        named.filter { it.year == null || aired == null || it.year <= aired }
    } else {
        val made = year ?: aired
        named.filter { it.year == null || made == null || abs(it.year - made) <= 1 }
    }
    return fitting.singleOrNull()
}

/** What the guide says stays. [owned] and its [known] details only fill the gaps. */
internal fun Programme.filledFrom(owned: PlexItem, known: PlexRichDetail?): Programme {
    val movie = owned.kind == PlexKind.MOVIE
    val own = rich ?: PlexRichDetail()
    return copy(
        summary = summary ?: owned.summary.takeIf { movie },
        rich = own.copy(
            contentRating = own.contentRating ?: known?.contentRating,
            releaseDate = own.releaseDate ?: known?.releaseDate.takeIf { movie },
            genres = own.genres.ifEmpty { known?.genres.orEmpty() },
            cast = own.cast.ifEmpty { known?.cast.orEmpty() },
            ratings = own.ratings.ifEmpty { known?.ratings.orEmpty() },
        ),
    )
}

/** [programme] with what [profile]'s own library knows about the same title. */
internal suspend fun PlexLibrary.complete(programme: Programme, profile: ProfileId): Programme {
    val kind = programme.libraryKind ?: return programme
    return withTimeoutOrNull(COMPLETE_LIMIT_MS) {
        val owned = programme.matchIn(library(kind, profile).first().orEmpty())
        if (owned == null) programme else programme.filledFrom(owned, richOf(owned.ratingKey, profile))
    } ?: programme
}
