package com.garulf.overwatch.plex

/** The best rated movies of two genres overlap too little in a large library, so read further to compare them. */
private const val COMPARE_LIMIT = 1000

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

/** The best rated movies that have a genre from every set in [genres]. Reads about [limit] per library. */
internal suspend fun PlexServerApi.moviesByGenre(
    sections: List<GenreSection>,
    genres: List<Set<String>>,
    decade: Int?,
    limit: Int,
): List<RatedMovie> = sections.flatMap { section ->
    val ids = genres.map { names -> names.mapNotNull { section.genres[genreName(it)] }.distinct() }
    if (ids.isEmpty() || ids.any { it.isEmpty() }) return@flatMap emptyList()
    val readUpTo = if (ids.size > 1) maxOf(limit, COMPARE_LIMIT) else limit
    val matches = ids.map { anyOf -> orEmptyIfRefused { bestRated(section, anyOf, decade, readUpTo) } }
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

/** One library or theme that Plex answers with an error shouldn't cost the others. A lost connection still fails. */
internal suspend fun <T> orEmptyIfRefused(block: suspend () -> List<T>): List<T> = try {
    block()
} catch (_: PlexRefusedException) {
    emptyList()
}
