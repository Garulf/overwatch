package com.garulf.overwatch.plex

import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull

private const val PAGE_SIZE = 100
private const val SHELF_LIMIT = 24

internal data class PlexShelf(val id: String, val title: String, val items: List<PlexItem>)
internal data class PlexCollection(
    val key: String,
    val title: String,
    val poster: String?,
    val section: String,
    val size: Int? = null,
)
internal data class PlexDiscovery(val sections: List<PlexSection>, val shelves: List<PlexShelf>)

class PlexBrowser internal constructor(
    internal val enabled: Flow<Boolean>,
    internal val viewer: Flow<PlexViewer?>,
    internal val discover: suspend (PlexViewer) -> PlexDiscovery?,
    internal val collections: suspend (PlexViewer) -> List<PlexCollection>?,
    internal val contents: suspend (PlexViewer, String) -> List<PlexItem>?,
    internal val history: Flow<List<PlexItem>?>,
    internal val refreshHistory: suspend () -> Unit,
    internal val kind: PlexKind = PlexKind.MOVIE,
) {
    internal constructor(repository: PlexRepository, profile: ProfileId, kind: PlexKind, enabled: Flow<Boolean>) : this(
        kind = kind,
        enabled = enabled,
        viewer = repository.viewer(profile),
        discover = { viewer -> repository.browse(viewer) { it.discover(kind) } },
        collections = { viewer -> repository.browse(viewer) { it.collections(kind) } },
        contents = { viewer, key -> repository.browse(viewer) { it.collectionTitles(key, kind) } },
        history = repository.recentlyPlayed(kind, profile),
        refreshHistory = { repository.refreshRecentlyPlayed(kind, profile) },
    )
}

internal fun String.validKey() = (toLongOrNull() ?: 0) > 0

private fun PlexKind.accepts(item: PlexItem) = item.kind == this || (this == PlexKind.SHOW && item.kind == PlexKind.EPISODE)

internal fun JsonObject.video(): PlexItem? = try {
    plexJson.decodeFromJsonElement<ItemDto>(this).toItem()?.takeIf { it.ratingKey.validKey() }
} catch (_: SerializationException) {
    null
}

internal fun JsonObject.field(name: String) = (get(name) as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
private fun JsonObject.objects(name: String) = (get(name) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
private fun String.container() = (plexJson.parseToJsonElement(this) as? JsonObject)?.get("MediaContainer") as? JsonObject

internal suspend fun PlexServerApi.discover(kind: PlexKind): PlexDiscovery {
    val sections = sections().filter { it.kind == kind && it.key.validKey() }
    val shelves = sections.flatMap { section ->
        val response = try {
            withTimeoutOrNull(4500) { browse("hubs/sections/${section.key}", mapOf("count" to SHELF_LIMIT.toString())) }
        } catch (e: PlexUnauthorizedException) {
            throw e
        } catch (_: IOException) {
            null
        }
        val hubs = try {
            response?.container()?.objects("Hub").orEmpty()
        } catch (_: SerializationException) {
            emptyList()
        }
        hubs.mapNotNull { hub ->
            val title = hub.field("title") ?: return@mapNotNull null
            val id = hub.field("hubIdentifier") ?: title
            if (id.contains("inprogress", true) || id.contains("continueWatching", true) ||
                id.contains("ondeck", true) || title.equals("Continue Watching", true)
            ) return@mapNotNull null
            val items = hub.objects("Metadata").mapNotNull { it.video() }
                .filter { kind.accepts(it) && (it.sectionKey == null || it.sectionKey == section.key) }
                .distinctBy { it.ratingKey }.take(SHELF_LIMIT)
            val name = if (sections.size > 1) "${section.title} · $title" else title
            PlexShelf("${section.key}/$id", name, items).takeIf { items.isNotEmpty() }
        }
    }
    return PlexDiscovery(sections, shelves.distinctBy { it.id })
}

internal suspend fun PlexServerApi.pages(
    path: String,
    query: Map<String, String> = emptyMap(),
    limit: Int = Int.MAX_VALUE,
    entries: String = "Metadata",
): List<JsonObject> {
    val results = mutableListOf<JsonObject>()
    val seen = mutableSetOf<List<String?>>()
    do {
        val body = browse(path, query, results.size, PAGE_SIZE) ?: break
        val container = try {
            body.container() ?: throw IOException("Missing Plex library data")
        } catch (_: SerializationException) {
            throw IOException("Unreadable Plex library data")
        }
        val page = container.objects(entries)
        if (page.isEmpty() || !seen.add(page.map { it.field("ratingKey") ?: it.field("key") })) break
        results += page
        val total = (container["totalSize"] as? JsonPrimitive)?.intOrNull
        if (total != null && results.size >= total || total == null && page.size < PAGE_SIZE) break
    } while (results.size < limit)
    return results.take(limit)
}

internal suspend fun PlexServerApi.collections(kind: PlexKind): List<PlexCollection> =
    sections().filter { it.kind == kind && it.key.validKey() }.flatMap { section ->
        pages("library/sections/${section.key}/collections").mapNotNull { entry ->
            if (entry.field("type") != "collection") return@mapNotNull null
            val key = entry.field("ratingKey")?.takeIf { it.validKey() } ?: return@mapNotNull null
            val title = entry.field("title") ?: return@mapNotNull null
            val thumb = entry.field("thumb")?.takeIf { it.startsWith("/library/") }
            PlexCollection(key, title, thumb, section.title, entry.field("childCount")?.toIntOrNull())
        }
    }.distinctBy { it.key }.sortedBy { it.title.lowercase() }

internal suspend fun PlexServerApi.collectionTitles(key: String, kind: PlexKind, limit: Int = Int.MAX_VALUE): List<PlexItem> {
    if (!key.validKey()) return emptyList()
    return pages("library/collections/$key/items", limit = limit).mapNotNull { it.video() }
        .filter { kind.accepts(it) }.distinctBy { it.ratingKey }
}
