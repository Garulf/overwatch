package com.garulf.overwatch.music

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val PAGE = 500
internal const val MOST_ITEMS = 5_000
private const val RECENT_ITEMS = 50

enum class MusicOrder(val label: String, internal val wire: String) {
    NAME("Name", "sort_name"),
    ARTIST("Artist", "artist_name"),
    NEWEST("Newest", "year_desc"),
    ADDED("Recently added", "timestamp_added_desc"),
    PLAYED("Most played", "play_count_desc"),
}

enum class MusicShelf(val title: String, internal val path: String?, val orders: List<MusicOrder>) {
    ALBUMS("Albums", "albums", MusicOrder.entries),
    ARTISTS("Artists", "artists", listOf(MusicOrder.NAME, MusicOrder.ADDED, MusicOrder.PLAYED)),
    PLAYLISTS("Playlists", "playlists", listOf(MusicOrder.NAME, MusicOrder.ADDED, MusicOrder.PLAYED)),
    SONGS("Songs", "tracks", listOf(MusicOrder.NAME, MusicOrder.ARTIST, MusicOrder.ADDED, MusicOrder.PLAYED)),
    RADIO("Radio", "radios", listOf(MusicOrder.NAME, MusicOrder.ADDED, MusicOrder.PLAYED)),
    RECENT("Recently played", null, emptyList()),
}

/** What the page can show: a shelf of the library, or the inside of an album, artist or playlist. */
sealed interface MusicView {
    data class Shelf(val shelf: MusicShelf, val order: MusicOrder = MusicOrder.NAME, val favorites: Boolean = false) : MusicView
    data class Inside(val item: MusicItem) : MusicView
}

/** Something to play: [media] in order, from [start] if it isn't the first. */
data class MusicPlay(val media: List<String>, val start: String? = null, val shuffle: Boolean = false)

interface MusicLibrary {
    /** The items of [view] so far, again each time more of them arrive. */
    fun items(view: MusicView): Flow<List<MusicItem>>
    suspend fun about(item: MusicItem): String?
    suspend fun players(): List<MusicPlayer>
    suspend fun play(player: String, play: MusicPlay)
}

internal class ServerMusicLibrary(private val server: MusicServer) : MusicLibrary {
    override fun items(view: MusicView): Flow<List<MusicItem>> = when (view) {
        is MusicView.Shelf -> if (view.shelf.path == null) recent() else paged("music/${view.shelf.path}/library_items") {
            put("order_by", view.order.wire)
            if (view.favorites) put("favorite", true)
        }
        is MusicView.Inside -> inside(view.item)
    }

    private fun recent() = flow {
        emit(
            load("music/recently_played_items") {
                put("limit", RECENT_ITEMS)
                putJsonArray("media_types") { MusicKind.entries.forEach { add(it.wire) } }
            },
        )
    }

    private fun inside(item: MusicItem): Flow<List<MusicItem>> {
        val command = when (item.kind) {
            MusicKind.ALBUM -> "music/albums/album_tracks"
            MusicKind.ARTIST -> "music/artists/artist_albums"
            else -> "music/playlists/playlist_tracks"
        }
        return paged(command) {
            put("item_id", item.id)
            put("provider_instance_id_or_domain", item.provider)
            if (item.kind == MusicKind.ARTIST) put("sort_field", "year")
        }
    }

    // Older servers send a whole list at once and the same again for every offset.
    private fun paged(command: String, args: JsonObjectBuilder.() -> Unit) = flow {
        val all = mutableListOf<MusicItem>()
        var offset = 0
        while (offset < MOST_ITEMS) {
            val page = server.command(command) {
                args()
                put("limit", PAGE)
                put("offset", offset)
            }
            val items = parseMusic(page, server.address)
            val repeated = offset > 0 && items == all.take(items.size)
            if (!repeated) all += items
            val last = repeated || page.list().size != PAGE
            emit(all.take(MOST_ITEMS))
            if (last) break
            offset += PAGE
        }
    }

    override suspend fun about(item: MusicItem): String? =
        server.command("music/item_by_uri") { put("uri", item.uri) }.field("metadata").field("description").text()?.trim()?.ifEmpty { null }

    override suspend fun players(): List<MusicPlayer> = parsePlayers(server.command("players/all"))

    override suspend fun play(player: String, play: MusicPlay) {
        server.command("player_queues/play_media") {
            put("queue_id", player)
            putJsonArray("media") { play.media.forEach { add(it) } }
            put("option", "replace")
            play.start?.let { put("start_item", it) }
            put("shuffle", play.shuffle)
        }
    }

    private suspend fun load(command: String, args: JsonObjectBuilder.() -> Unit) = parseMusic(server.command(command, args), server.address)
}
