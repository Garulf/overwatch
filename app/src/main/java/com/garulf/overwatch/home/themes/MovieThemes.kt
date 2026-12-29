package com.garulf.overwatch.home.themes

import com.garulf.overwatch.plex.PlexItem
import java.time.Month

/**
 * A row Overwatch fills by itself. Themes with [genres] are asked from Plex, a movie needs one genre
 * from every set. The others only look at what the cached library knows.
 */
internal data class MovieTheme(
    val key: String,
    val title: String,
    val genres: List<Set<String>> = emptyList(),
    val years: IntRange? = null,
    val minutes: IntRange? = null,
    val words: Set<String> = emptySet(),
    val familyFriendly: Boolean = false,
    val month: Month? = null,
) {
    /** Plex filters by whole decades only. */
    val decade: Int? = years?.takeIf { it.first % 10 == 0 && it.last == it.first + 9 }?.first

    fun accepts(movie: PlexItem, contentRating: String? = null): Boolean =
        (years == null || (movie.year ?: 0) in years) &&
            (minutes == null || ((movie.durationMs ?: 0L) / 60_000L).toInt() in minutes) &&
            (words.isEmpty() || words.any { movie.title.contains(it, true) || movie.summary.orEmpty().contains(it, true) }) &&
            (!familyFriendly || contentRating?.substringAfterLast('/')?.uppercase() in FAMILY_RATINGS)
}

private val FAMILY_RATINGS = setOf("G", "PG", "U", "TV-Y", "TV-Y7", "TV-G", "TV-PG")

private val ACTION = setOf("Action")
private val ADVENTURE = setOf("Adventure")
private val ANIMATION = setOf("Animation", "Anime")
private val COMEDY = setOf("Comedy")
private val CRIME = setOf("Crime")
private val FAMILY = setOf("Family", "Children", "Kids")
private val FANTASY = setOf("Fantasy")
private val HORROR = setOf("Horror")
private val MYSTERY = setOf("Mystery")
private val ROMANCE = setOf("Romance")
private val SCI_FI = setOf("Science Fiction", "Sci-Fi")
private val THRILLER = setOf("Thriller", "Suspense")
private val TRUE_STORIES = setOf("Documentary", "Biography")
private val WAR = setOf("War")
private val WESTERN = setOf("Western")

internal val MOVIE_THEMES = listOf(
    MovieTheme("family-fun", "Family fun", listOf(FAMILY + ANIMATION), familyFriendly = true),
    MovieTheme("80s-adventure", "80s adventures", listOf(ADVENTURE), years = 1980..1989),
    MovieTheme("90s-action", "90s action classics", listOf(ACTION), years = 1990..1999),
    MovieTheme("2000s-comedy", "2000s comedies", listOf(COMEDY), years = 2000..2009),
    MovieTheme("90s-thriller", "90s thrillers", listOf(THRILLER), years = 1990..1999),
    MovieTheme("80s-horror", "80s horror", listOf(HORROR), years = 1980..1989),
    MovieTheme("animated", "Animated favorites", listOf(ANIMATION)),
    MovieTheme("date-night", "Date night", listOf(ROMANCE, COMEDY)),
    MovieTheme("feel-good", "Feel-good comedies", listOf(COMEDY)),
    MovieTheme("edge-of-your-seat", "Edge of your seat", listOf(THRILLER)),
    MovieTheme("sci-fi", "Space and sci-fi", listOf(SCI_FI)),
    MovieTheme("fantasy", "Fantasy worlds", listOf(FANTASY)),
    MovieTheme("whodunit", "Whodunits", listOf(MYSTERY)),
    MovieTheme("crime", "Crime stories", listOf(CRIME)),
    MovieTheme("war", "War stories", listOf(WAR)),
    MovieTheme("western", "Westerns", listOf(WESTERN)),
    MovieTheme("true-story", "True stories", listOf(TRUE_STORIES)),
    MovieTheme("black-and-white", "Black-and-white era", years = 1900..1959),
    MovieTheme("short", "Under 90 minutes", minutes = 60..89),
    MovieTheme("epic", "Epic length", minutes = 150..600),
    MovieTheme("halloween", "Halloween", listOf(HORROR), month = Month.OCTOBER),
    MovieTheme("christmas", "Christmas movies", words = setOf("Christmas", "Santa Claus"), month = Month.DECEMBER),
)

private val halloweenName = Regex("\\bhalloween\\b", RegexOption.IGNORE_CASE)
private val christmasName = Regex("\\b(christmas|holidays?)\\b", RegexOption.IGNORE_CASE)

/** The only month a collection with this title belongs on Home, or null for all year. */
internal fun collectionMonth(title: String): Month? = when {
    halloweenName.containsMatchIn(title) -> Month.OCTOBER
    christmasName.containsMatchIn(title) -> Month.DECEMBER
    else -> null
}
