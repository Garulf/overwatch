package com.garulf.overwatch.web

import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.episodeNumbers
import com.garulf.overwatch.plex.play.formatRuntime
import com.garulf.overwatch.search.*
import com.garulf.overwatch.web.registry.int
import com.garulf.overwatch.web.registry.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

internal enum class Shelf { APP, MOVIE, SHOW, GAME, VIDEO, EPISODE, SEASON }

internal class PhoneLibrary(
    private val titles: suspend (Shelf) -> List<SearchResult>,
    private val children: suspend (String) -> List<SearchResult.Media>,
    private val thumbnail: suspend (SearchResult) -> String?,
    private val play: suspend (SearchResult) -> Boolean,
) {
    private val covers = object : LinkedHashMap<String, SearchResult>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SearchResult>) = size > 256
    }

    private suspend fun items(shelf: Shelf, body: JsonObject): List<SearchResult>? {
        if (shelf != Shelf.SEASON && (shelf != Shelf.EPISODE || "show" !in body)) return titles(shelf)
        val show = titles(Shelf.SHOW).filterIsInstance<SearchResult.Media>()
            .singleOrNull { it.key == body.text("show") } ?: return null
        val seasons = children(show.item.ratingKey).filter { it.item.kind == PlexKind.SEASON }
        if (shelf == Shelf.SEASON) return seasons
        val season = seasons.singleOrNull { it.key == body.text("season") } ?: return null
        return children(season.item.ratingKey).filter { it.item.kind == PlexKind.EPISODE }
    }

    suspend fun handle(body: JsonObject, allowed: () -> Boolean): JsonObject? {
        val action = body.text("action")
        if (action == "art") {
            val item = covers[body.text("key") ?: return null] ?: return null
            val image = thumbnail(item) ?: return null
            return if (allowed()) buildJsonObject { put("jpeg", image) } else null
        }
        val shelf = Shelf.entries.firstOrNull { it.name == body.text("shelf") } ?: return null
        if (action == "play") {
            if (shelf == Shelf.SHOW || shelf == Shelf.SEASON) return null
            val key = body.text("key") ?: return null
            val item = items(shelf, body)?.singleOrNull { it.key == key } ?: return null
            if (!allowed()) return null
            val started = play(item)
            return buildJsonObject { put("sent", started) }
        }
        if (action != "browse") return null
        val offset = body.int("offset") ?: 0
        val limit = body.int("limit") ?: 36
        val query = body.text("text").orEmpty().trim()
        if (offset < 0 || limit !in 1..48 || query.length > 256) return null
        val all = items(shelf, body) ?: return null
        val (total, page) = withContext(Dispatchers.Default) {
            val matches = if (query.isEmpty()) all else all.filter { it.title.contains(query, ignoreCase = true) }
            matches.size to matches.drop(offset).take(limit)
        }
        if (!allowed()) return null
        return buildJsonObject {
            put("total", total)
            putJsonArray("items") {
                for (item in page) {
                    covers[item.key] = item
                    addJsonObject {
                        put("key", item.key)
                        put("title", item.title)
                        put("kind", shelf.name)
                        when (item) {
                            is SearchResult.Media -> {
                                val media = item.item
                                put("subtitle", (episodeNumbers(media) + listOfNotNull(
                                    media.year?.toString(), formatRuntime(media.durationMs),
                                )).joinToString(" · "))
                                put("description", media.summary?.take(600))
                                put("resume", media.viewOffsetMs > 0)
                            }
                            is SearchResult.Video -> put("subtitle", item.video.channelTitle)
                            is SearchResult.Game -> put("subtitle", if (item.entry.steam != null) "Steam" else "PC")
                            is SearchResult.App -> put("subtitle", if (item.app.isGame) "Android game" else "Android TV")
                        }
                    }
                }
            }
        }
    }
}
