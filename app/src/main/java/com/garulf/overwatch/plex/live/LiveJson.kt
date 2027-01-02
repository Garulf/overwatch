package com.garulf.overwatch.plex.live

import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexPerson
import com.garulf.overwatch.plex.PlexRating
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.plexRating
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A day of programmes is kept in memory, so each has only its leading names. */
private const val CAST_KEPT = 12
private const val DATE_LENGTH = 10
private const val MILLISECONDS_FROM = 100_000_000_000L
private val CHANNEL_LINKS = listOf("channelGridKey", "gridKey", "channelIdentifier", "channelID", "id", "key")

internal fun JsonObject.isProtected() = text("drm").let { it == "true" || it == "1" }

/** Each time this programme is on, with the entry that says so. */
internal fun JsonObject.airings(picture: (String) -> Any = { it }): List<Pair<JsonObject, Programme>> = objects("Media").mapNotNull { media ->
    val start = media.time("beginsAt") ?: return@mapNotNull null
    val end = media.time("endsAt") ?: return@mapNotNull null
    val title = text("title") ?: text("grandparentTitle") ?: return@mapNotNull null
    if (end <= start) return@mapNotNull null
    val show = text("grandparentTitle")
    val art = text("art") ?: text("thumb") ?: text("grandparentArt")
    media to Programme(
        title.removePrefix("$show - "), show, text("summary"), start, end, art?.let(picture),
        kind = PlexKind.entries.firstOrNull { it.apiType == text("type") },
        year = text("year")?.toIntOrNull(),
        rich = rich(),
    )
}

private fun JsonObject.rich(): PlexRichDetail? = PlexRichDetail(
    contentRating = text("contentRating"),
    releaseDate = text("originallyAvailableAt")?.take(DATE_LENGTH),
    genres = objects("Genre").mapNotNull { it.text("tag") },
    cast = objects("Role").take(CAST_KEPT).mapNotNull { person ->
        person.text("tag")?.let { PlexPerson(person.text("id"), it, person.text("role"), person.text("thumb")) }
    },
    ratings = ratings(),
).takeIf { it != PlexRichDetail() }

private fun JsonObject.ratings(): List<PlexRating> {
    val listed = objects("Rating").mapNotNull { plexRating(it.text("image"), it.text("type") == "critic", it.text("value")?.toDoubleOrNull()) }
    return listed.ifEmpty {
        listOfNotNull(
            plexRating(text("ratingImage"), critic = true, text("rating")?.toDoubleOrNull()),
            plexRating(text("audienceRatingImage"), critic = false, text("audienceRating")?.toDoubleOrNull()),
        )
    }
}

internal fun JsonObject.channelIn(ids: Map<String, String>, media: JsonObject): String? =
    (listOf(media) + objects("Channel")).firstNotNullOfOrNull { place ->
        CHANNEL_LINKS.firstNotNullOfOrNull { name -> place.text(name)?.let(ids::get) }
    }

internal fun List<Programme>.within(fromMs: Long, untilMs: Long): List<Programme> =
    filter { it.endMs > fromMs && it.startMs < untilMs }.distinctBy { it.startMs }.sortedBy { it.startMs }

internal fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject

internal fun JsonObject.objects(name: String): List<JsonObject> = (this[name] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

internal fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

/** Plex gives seconds in some places and milliseconds in others. */
internal fun JsonObject.time(name: String): Long? = text(name)?.toLongOrNull()?.let { if (it >= MILLISECONDS_FROM) it else it * 1000 }
