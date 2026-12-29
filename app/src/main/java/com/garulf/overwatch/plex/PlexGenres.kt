package com.garulf.overwatch.plex

import java.io.IOException

/** A movie library with its genre ids by [genreName]. */
internal class GenreSection(val key: String, val genres: Map<String, String>)

internal class RatedMovie(val item: PlexItem, val contentRating: String?, val rating: Double?)

/** Plex agents write the same genre as "Sci-Fi" or "Sci Fi", so only letters count. */
internal fun genreName(title: String): String = title.lowercase().filter { it.isLetter() }

internal suspend fun PlexServerApi.genreSections(): List<GenreSection> =
    sections().filter { it.kind == PlexKind.MOVIE && it.key.validKey() }.map { section ->
        val genres = orEmptyIfRefused {
            pages("library/sections/${section.key}/genre", movieQuery, entries = "Directory")
        }
        GenreSection(section.key, genres.mapNotNull { entry ->
            val id = entry.field("key")?.takeIf { it.validKey() } ?: return@mapNotNull null
            genreName(entry.field("title").orEmpty()) to id
        }.toMap())
    }

/** The best rated movies that have a genre from every set in [genres]. Reads at most [limit] per library and set. */
internal suspend fun PlexServerApi.moviesByGenre(
    sections: List<GenreSection>,
    genres: List<Set<String>>,
    decade: Int?,
    limit: Int,
): List<RatedMovie> = sections.flatMap { section ->
    val ids = genres.map { names -> names.mapNotNull { section.genres[genreName(it)] }.distinct() }
    if (ids.isEmpty() || ids.any { it.isEmpty() }) return@flatMap emptyList()
    val matches = ids.map { anyOf -> orEmptyIfRefused { bestRated(section, anyOf, decade, limit) } }
    val inAll = matches.map { movies -> movies.mapTo(hashSetOf()) { it.item.ratingKey } }.reduce { all, next -> all.apply { retainAll(next) } }
    matches.first().filter { it.item.ratingKey in inAll }
}.distinctBy { it.item.ratingKey }.sortedByDescending { it.rating ?: 0.0 }

private val movieQuery = mapOf("type" to PlexKind.MOVIE.typeNumber.toString())

private suspend fun PlexServerApi.bestRated(section: GenreSection, genres: List<String>, decade: Int?, limit: Int): List<RatedMovie> {
    val query = buildMap {
        putAll(movieQuery)
        put("genre", genres.joinToString(","))
        decade?.let { put("decade", it.toString()) }
        put("sort", "audienceRating:desc")
    }
    return pages("library/sections/${section.key}/all", query, limit).mapNotNull { entry ->
        val movie = entry.video()?.takeIf { it.kind == PlexKind.MOVIE } ?: return@mapNotNull null
        RatedMovie(
            movie.copy(sectionKey = movie.sectionKey ?: section.key),
            entry.field("contentRating"),
            entry.field("audienceRating")?.toDoubleOrNull(),
        )
    }
}

/** One library or theme that Plex won't answer for shouldn't cost the others. */
internal suspend fun <T> orEmptyIfRefused(block: suspend () -> List<T>): List<T> = try {
    block()
} catch (e: PlexUnauthorizedException) {
    throw e
} catch (_: IOException) {
    emptyList()
}
