package com.garulf.overwatch.home.themes

import com.garulf.overwatch.home.band.ThemedRowId
import com.garulf.overwatch.plex.GenreSection
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexServerApi
import com.garulf.overwatch.plex.collectionTitles
import com.garulf.overwatch.plex.collections
import com.garulf.overwatch.plex.genreSections
import com.garulf.overwatch.plex.moviesByGenre
import com.garulf.overwatch.plex.orEmptyIfRefused
import com.garulf.overwatch.plex.player.COMMERCIALS_COLLECTION
import com.garulf.overwatch.plex.player.commercials
import java.time.Month
import kotlin.random.Random

internal const val THEMED_ROWS = 3
internal const val ROW_MOVIES = 16
private const val THEME_ROWS = 2
private const val MIN_THEME_MOVIES = 8
private const val MIN_COLLECTION_MOVIES = 4
private const val PREVIEW_LIMIT = 200
private const val ALL_LIMIT = 5000

internal data class ThemeOptions(val themes: Boolean = true, val collections: Boolean = true) {
    val any get() = themes || collections
}

internal sealed interface RowSubject {
    val id: ThemedRowId
    val minimum: Int

    data class Theme(val theme: MovieTheme) : RowSubject {
        override val id = ThemedRowId(theme.key, theme.title)
        override val minimum get() = MIN_THEME_MOVIES
    }

    data class Collection(val collection: PlexCollection) : RowSubject {
        override val id = ThemedRowId("collection:${collection.key}", collection.title)
        override val minimum get() = MIN_COLLECTION_MOVIES
    }
}

internal class ThemedRow(val subject: RowSubject, val movies: List<PlexItem>) {
    val id get() = subject.id
}

/** [previous] rows only come back when nothing else can fill their place. */
internal class ThemeRequest(
    val options: ThemeOptions,
    val hour: Long,
    val month: Month,
    val profile: String,
    val previous: Set<ThemedRowId> = emptySet(),
    val library: List<PlexItem> = emptyList(),
)

internal suspend fun PlexServerApi.chooseThemedRows(request: ThemeRequest): List<ThemedRow> {
    val random = Random(31 * request.hour + request.profile.hashCode())
    val sections = if (request.options.themes) genreSections() else emptyList()
    val (oldThemes, newThemes) = seasonalThemes(request).shuffled(random).partition { it.id in request.previous }
    val found = if (request.options.themes) orEmptyIfRefused { collections(PlexKind.MOVIE) } else collections(PlexKind.MOVIE)
    val (oldCollections, newCollections) = eligibleCollections(request, found).shuffled(random).partition { it.id in request.previous }
    val themes = newThemes.iterator()
    val rows = mutableListOf<ThemedRow>()
    val clips = found.commercials()?.let { orEmptyIfRefused { collectionTitles(it.key, PlexKind.MOVIE) } }.orEmpty()
    val shown = clips.mapTo(mutableSetOf()) { it.ratingKey }

    suspend fun fill(subjects: Iterator<RowSubject>, upTo: Int) {
        while (rows.size < upTo && subjects.hasNext()) {
            val subject = subjects.next()
            val movies = moviesFor(subject, sections, request.library, PREVIEW_LIMIT).filter { it.ratingKey !in shown }
            if (movies.size < subject.minimum) continue
            val picked = (if (subject.bestFirst) movies else movies.shuffled(random)).pick(random)
            picked.mapTo(shown) { it.ratingKey }
            rows += ThemedRow(subject, picked)
        }
    }
    fill(themes, THEME_ROWS)
    fill(newCollections.iterator(), THEMED_ROWS)
    fill(themes, THEMED_ROWS)
    fill((oldThemes + oldCollections).iterator(), THEMED_ROWS)
    return rows.shuffled(random)
}

/** Every movie that fits, for playing the whole row. */
internal suspend fun PlexServerApi.allMoviesFor(subject: RowSubject, library: List<PlexItem>): List<PlexItem> {
    val sections = if (subject.bestFirst) genreSections() else emptyList()
    return moviesFor(subject, sections, library, ALL_LIMIT)
}

/** Only genre themes come from Plex sorted by rating. */
private val RowSubject.bestFirst get() = this is RowSubject.Theme && theme.genres.isNotEmpty()

private fun seasonalThemes(request: ThemeRequest): List<RowSubject> =
    if (!request.options.themes) emptyList()
    else MOVIE_THEMES.filter { it.month == null || it.month == request.month }.map { RowSubject.Theme(it) }

private fun eligibleCollections(request: ThemeRequest, collections: List<PlexCollection>): List<RowSubject> {
    if (!request.options.collections) return emptyList()
    return collections.filter { collection ->
        val month = collectionMonth(collection.title)
        !collection.title.equals(COMMERCIALS_COLLECTION, ignoreCase = true) &&
            (collection.size ?: MIN_COLLECTION_MOVIES) >= MIN_COLLECTION_MOVIES &&
            (month == null || month == request.month)
    }.map { RowSubject.Collection(it) }
}

private suspend fun PlexServerApi.moviesFor(
    subject: RowSubject,
    sections: List<GenreSection>,
    library: List<PlexItem>,
    limit: Int,
): List<PlexItem> = when (subject) {
    is RowSubject.Collection -> orEmptyIfRefused { collectionTitles(subject.collection.key, PlexKind.MOVIE, limit) }
    is RowSubject.Theme -> with(subject.theme) {
        if (genres.isEmpty()) library.filter { accepts(it) }
        else moviesByGenre(sections, genres, decade, limit).filter { accepts(it.item, it.contentRating) }.map { it.item }
    }
}

/** Unwatched movies first, drawn from the start of the list, where the best rated ones are. */
private fun List<PlexItem>.pick(random: Random): List<PlexItem> {
    val (watched, unwatched) = partition { it.viewCount > 0 }
    return (unwatched.take(POOL).shuffled(random) + watched.take(POOL).shuffled(random)).take(ROW_MOVIES)
}

private const val POOL = 48
