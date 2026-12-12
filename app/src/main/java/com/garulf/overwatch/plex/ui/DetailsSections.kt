package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexPerson
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.RelatedRow
import com.garulf.overwatch.plex.ratingsText
import com.garulf.overwatch.ui.DetailRow
import com.garulf.overwatch.ui.detailRows
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

const val CAST_AND_CREW = "Cast & crew"
const val GUEST_STARS = "Guest stars"
const val CAST = "Cast"
private val DATE_FORMAT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/** A section under a Plex page's first screen. */
sealed interface DetailsSection {
    val key: String
    val title: String

    data class People(override val key: String, override val title: String, val people: List<PersonCard>) : DetailsSection

    data class Posters(override val key: String, override val title: String, val items: List<PlexItem>) : DetailsSection
}

/** "2001-09-28" as "28 Sep 2001"; anything unreadable is left out. */
fun formatReleaseDate(date: String?): String? = try {
    date?.let { LocalDate.parse(it).format(DATE_FORMAT) }
} catch (e: DateTimeParseException) {
    null
}

fun movieDetailRows(rich: PlexRichDetail?): List<DetailRow> {
    rich ?: return emptyList()
    return detailRows(
        "Director" to names(rich.directors),
        "Writers" to names(rich.writers),
        "Studio" to rich.studio,
        "Genres" to rich.genres.joinToString(", ").ifEmpty { null },
        "Rated" to rich.contentRating,
        "Released" to formatReleaseDate(rich.releaseDate),
        "Ratings" to ratingsText(rich.ratings),
        "Video" to rich.video,
        "Audio" to rich.audio,
    )
}

fun episodeDetailRows(rich: PlexRichDetail?): List<DetailRow> {
    rich ?: return emptyList()
    return detailRows(
        "Director" to names(rich.directors),
        "Writers" to names(rich.writers),
        "Aired" to formatReleaseDate(rich.releaseDate),
        "Rated" to rich.contentRating,
        "Video" to rich.video,
        "Audio" to rich.audio,
    )
}

fun showDetailRows(rich: PlexRichDetail?): List<DetailRow> {
    rich ?: return emptyList()
    return detailRows(
        "Network" to rich.network,
        "Studio" to rich.studio,
        "Genres" to rich.genres.joinToString(", ").ifEmpty { null },
        "Rated" to rich.contentRating,
        "First aired" to formatReleaseDate(rich.releaseDate),
        "Ratings" to ratingsText(rich.ratings),
    )
}

private fun names(people: List<PlexPerson>) = people.joinToString(", ") { it.name }.ifEmpty { null }

fun castCards(cast: List<PlexPerson>, prefix: String = "cast"): List<PersonCard> =
    cast.mapIndexed { index, person -> PersonCard("$prefix:$index", person.name, person.role, person.thumb) }

private fun crewCards(people: List<PlexPerson>, job: String): List<PersonCard> =
    people.mapIndexed { index, person -> PersonCard("${job.lowercase()}:$index", person.name, job, person.thumb) }

/** A movie page's sections: cast and crew, Plex's related rows, then the movie's collection. */
fun movieSections(item: PlexItem, rich: PlexRichDetail?, related: List<RelatedRow>, collection: List<PlexItem>): List<DetailsSection> {
    val people = rich?.let { castCards(it.cast) + crewCards(it.directors, "Director") + crewCards(it.writers, "Writer") }.orEmpty()
    val rows = related.mapIndexed { index, row -> DetailsSection.Posters("related:$index", row.title, row.items) }
    val shown = related.flatMapTo(HashSet()) { row -> row.items.map { it.ratingKey } }
    val inCollection = collection.filter { it.ratingKey != item.ratingKey }
    val collectionRow = rich?.collection?.takeIf { inCollection.any { it.ratingKey !in shown } }?.let {
        DetailsSection.Posters("collection", "${it.name} collection", inCollection)
    }
    return listOfNotNull(people.takeIf { it.isNotEmpty() }?.let { DetailsSection.People("people", CAST_AND_CREW, it) }) +
        rows + listOfNotNull(collectionRow)
}

/** An episode page's sections: guest stars, the rest of its season, then the show's cast when it is loaded. */
fun episodeSections(item: PlexItem, rich: PlexRichDetail?, season: List<PlexItem>?, show: PlexRichDetail?): List<DetailsSection> {
    val guests = rich?.cast.orEmpty()
    val others = season.orEmpty().filter { it.ratingKey != item.ratingKey && it.kind == PlexKind.EPISODE }
    return listOfNotNull(
        guests.takeIf { it.isNotEmpty() }?.let { DetailsSection.People("guests", GUEST_STARS, castCards(it, "guest")) },
        others.takeIf { it.isNotEmpty() }?.let {
            DetailsSection.Posters("season", "More from ${seasonName(item)}", it)
        },
        show?.cast?.takeIf { it.isNotEmpty() }?.let { DetailsSection.People("show-cast", CAST, castCards(it)) },
    )
}

private fun seasonName(item: PlexItem) = when (val season = item.parentIndex) {
    null -> item.parentTitle ?: "this season"
    0 -> "Specials"
    else -> "Season $season"
}

/** A show page's rows under its About block: the cast, then Plex's related rows. */
fun showSections(rich: PlexRichDetail?, related: List<RelatedRow>): List<DetailsSection> {
    val cast = rich?.cast.orEmpty()
    return listOfNotNull(cast.takeIf { it.isNotEmpty() }?.let { DetailsSection.People("cast", CAST, castCards(it)) }) +
        related.mapIndexed { index, row -> DetailsSection.Posters("related:$index", row.title, row.items) }
}
