package com.garulf.overwatch.plex.live

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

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
    media to Programme(title.removePrefix("$show - "), show, text("summary"), start, end, art?.let(picture))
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
