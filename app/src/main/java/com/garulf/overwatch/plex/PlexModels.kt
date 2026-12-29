package com.garulf.overwatch.plex

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

internal val plexJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}

@Serializable
internal class ContainerResponse(@SerialName("MediaContainer") val container: Container = Container())

@Serializable
internal class Container(
    val totalSize: Int? = null,
    @SerialName("Directory") val directories: List<SectionDto> = emptyList(),
    @SerialName("Metadata") val metadata: List<ItemDto> = emptyList(),
    @SerialName("Hub") val hubs: List<HubDto> = emptyList(),
)

@Serializable
internal class HubDto(
    val hubIdentifier: String? = null,
    val title: String? = null,
    val key: String? = null,
    val hubKey: String? = null,
    @SerialName("Metadata") val metadata: List<ItemDto> = emptyList(),
)

@Serializable
internal class SectionDto(val key: String, val type: String, val title: String = "")

@Serializable
internal class ItemDto(
    val ratingKey: String,
    val type: String,
    val title: String = "",
    val titleSort: String? = null,
    val year: Int? = null,
    val summary: String? = null,
    val thumb: String? = null,
    val art: String? = null,
    val duration: Long? = null,
    val addedAt: Long? = null,
    val librarySectionID: JsonPrimitive? = null,
    val parentRatingKey: String? = null,
    val grandparentRatingKey: String? = null,
    val parentTitle: String? = null,
    val grandparentTitle: String? = null,
    val grandparentThumb: String? = null,
    val grandparentArt: String? = null,
    val index: Int? = null,
    val parentIndex: Int? = null,
    val leafCount: Int? = null,
    val childCount: Int? = null,
    val viewOffset: Long? = null,
    val viewCount: Int? = null,
    val lastViewedAt: Long? = null,
    val viewedLeafCount: Int? = null,
    @SerialName("Image") val images: List<ImageDto> = emptyList(),
    @SerialName("Media") val media: List<MediaDto> = emptyList(),
    @SerialName("Marker") val markers: List<MarkerDto> = emptyList(),
    @SerialName("Chapter") val chapters: List<ChapterDto> = emptyList(),
    @SerialName("OnDeck") val onDeck: OnDeckDto? = null,
    @SerialName("User") val user: SessionUserDto? = null,
    @SerialName("Player") val player: SessionPlayerDto? = null,
    @SerialName("Session") val session: SessionDto? = null,
    val tagline: String? = null,
    val studio: String? = null,
    val network: String? = null,
    val contentRating: String? = null,
    val originallyAvailableAt: String? = null,
    val rating: Double? = null,
    val ratingImage: String? = null,
    val audienceRating: Double? = null,
    val audienceRatingImage: String? = null,
    @SerialName("Role") val roles: List<TagDto> = emptyList(),
    @SerialName("Director") val directors: List<TagDto> = emptyList(),
    @SerialName("Writer") val writers: List<TagDto> = emptyList(),
    @SerialName("Genre") val genres: List<TagDto> = emptyList(),
    @SerialName("Collection") val collections: List<TagDto> = emptyList(),
    @SerialName("Rating") val ratings: List<RatingDto> = emptyList(),
)

@Serializable
internal class TagDto(
    val id: JsonPrimitive? = null,
    val tag: String = "",
    val role: String? = null,
    val thumb: String? = null,
)

@Serializable
internal class RatingDto(val image: String? = null, val type: String? = null, val value: Double? = null)

@Serializable
internal class SessionUserDto(val id: JsonPrimitive? = null)

@Serializable
internal class SessionPlayerDto(val title: String? = null, val state: String? = null, val machineIdentifier: String? = null)

@Serializable
internal class SessionDto(val id: String? = null)

@Serializable
internal class ImageDto(val type: String? = null, val url: String? = null)

@Serializable
internal class OnDeckDto(@SerialName("Metadata") val metadata: JsonElement? = null)

@Serializable
internal class MarkerDto(
    val type: String = "",
    val startTimeOffset: Long? = null,
    val endTimeOffset: Long? = null,
)

@Serializable
internal class ChapterDto(
    val tag: String? = null,
    val title: String? = null,
    val startTimeOffset: Long? = null,
)

@Serializable
internal class MediaDto(
    val videoResolution: String? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val bitrate: Int? = null,
    @SerialName("Part") val parts: List<PartDto> = emptyList(),
)

@Serializable
internal class PartDto(
    val id: Long,
    val key: String? = null,
    val duration: Long? = null,
    @SerialName("Stream") val streams: List<StreamDto> = emptyList(),
)

@Serializable
internal class StreamDto(
    val id: Long,
    val streamType: Int = 0,
    val displayTitle: String? = null,
    val title: String? = null,
    val selected: Boolean = false,
    val key: String? = null,
    val index: Int? = null,
    val codec: String? = null,
    val languageCode: String? = null,
    val languageTag: String? = null,
    val colorTrc: String? = null,
    @SerialName("DOVIPresent") val doviPresent: JsonPrimitive? = null,
)

private fun kindOf(apiType: String): PlexKind? = PlexKind.entries.firstOrNull { it.apiType == apiType }

internal fun ItemDto.toItem(): PlexItem? {
    val kind = kindOf(type) ?: return null
    return PlexItem(
        ratingKey = ratingKey,
        kind = kind,
        title = title,
        titleSort = titleSort,
        year = year,
        summary = summary,
        thumb = thumb,
        art = art,
        durationMs = duration,
        addedAt = addedAt?.times(1000),
        sectionKey = librarySectionID?.content,
        parentRatingKey = parentRatingKey,
        grandparentRatingKey = grandparentRatingKey,
        parentTitle = parentTitle,
        grandparentTitle = grandparentTitle,
        grandparentThumb = grandparentThumb,
        grandparentArt = grandparentArt,
        index = index,
        parentIndex = parentIndex,
        leafCount = leafCount,
        childCount = childCount,
        resolution = media.firstOrNull()?.videoResolution,
        viewOffsetMs = viewOffset ?: 0L,
        viewCount = viewCount ?: 0,
        lastViewedAt = lastViewedAt?.times(1000),
        viewedLeafCount = viewedLeafCount,
    )
}

internal fun parseContainer(body: String): Container = plexJson.decodeFromString<ContainerResponse>(body).container

internal fun Container.items(): List<PlexItem> =
    (metadata + hubs.flatMap { it.metadata }).mapNotNull { it.toItem() }

@Serializable
internal class MetadataResponse(@SerialName("MediaContainer") val container: MetadataContainer = MetadataContainer())

@Serializable
internal class MetadataContainer(@SerialName("Metadata") val metadata: List<JsonElement> = emptyList())

internal fun parseChildren(body: String): List<PlexItem> =
    plexJson.decodeFromString<MetadataResponse>(body).container.metadata.mapNotNull { element ->
        val entry = element as? JsonObject ?: return@mapNotNull null
        val key = (entry["key"] as? JsonPrimitive)?.content
        if (key?.endsWith("/allLeaves") == true || "ratingKey" !in entry) return@mapNotNull null
        plexJson.decodeFromJsonElement<ItemDto>(entry).toItem()
    }

internal fun parseSessions(body: String): List<PlexSession> =
    plexJson.decodeFromString<MetadataResponse>(body).container.metadata.mapNotNull { element ->
        runCatching { plexJson.decodeFromJsonElement<ItemDto>(element) }.getOrNull()?.toSession()
    }

private fun ItemDto.toSession(): PlexSession? {
    val kind = kindOf(type)?.takeIf { it == PlexKind.MOVIE || it == PlexKind.EPISODE } ?: return null
    val episode = kind == PlexKind.EPISODE
    return PlexSession(
        userId = user?.id?.content?.toLongOrNull(),
        title = if (episode) grandparentTitle ?: title else title,
        season = parentIndex.takeIf { episode },
        episode = index.takeIf { episode },
        viewOffsetMs = viewOffset,
        durationMs = duration,
        player = player?.title,
        paused = player?.state == "paused",
        artPath = if (episode) grandparentArt else art,
        ratingKey = ratingKey,
        showKey = grandparentRatingKey.takeIf { episode },
        playerId = player?.machineIdentifier,
        sessionId = session?.id,
    )
}

internal fun parsePlexItems(body: String): List<PlexItem> = parseContainer(body).items()

internal fun parseHubs(body: String): List<PlexHub> =
    parseContainer(body).hubs.map { hub ->
        PlexHub(
            identifier = hub.hubIdentifier.orEmpty(),
            title = hub.title.orEmpty(),
            key = hub.hubKey ?: hub.key,
            items = hub.metadata.mapNotNull { it.toItem() },
        )
    }

internal fun parseSections(body: String): List<PlexSection> =
    parseContainer(body).directories.mapNotNull { dto ->
        kindOf(dto.type)?.takeIf { it == PlexKind.MOVIE || it == PlexKind.SHOW }
            ?.let { PlexSection(dto.key, it, dto.title) }
    }

internal fun parsePlexDetail(body: String): PlexDetail? = parseContainer(body).metadata.firstOrNull()?.toDetail()

internal fun ItemDto.toDetail(): PlexDetail? {
    val item = toItem() ?: return null
    val part = media.firstOrNull()?.parts?.firstOrNull()
    return PlexDetail(
        item = item,
        partId = part?.id,
        streams = part?.streams.orEmpty().mapNotNull { it.toStream() },
        versionCount = media.size,
        clearLogo = images.firstOrNull { it.type == "clearLogo" }?.url,
        onDeck = onDeck?.metadata?.firstObject()?.let { plexJson.decodeFromJsonElement<ItemDto>(it).toItem() },
        rich = toRichDetail(),
    )
}

internal fun StreamDto.toStream(): PlexStream? {
    val kind = when (streamType) {
        2 -> StreamKind.AUDIO
        3 -> StreamKind.SUBTITLE
        else -> return null
    }
    return PlexStream(id, kind, displayTitle ?: title ?: "Track $id", selected)
}

private fun JsonElement.firstObject(): JsonObject? = when (this) {
    is JsonObject -> this
    is JsonArray -> firstOrNull() as? JsonObject
    else -> null
}
