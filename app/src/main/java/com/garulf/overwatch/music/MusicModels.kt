package com.garulf.overwatch.music

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl

private val silentPlayers = setOf("protocol", "display", "visualizer", "light", "source", "controller")

enum class MusicKind(internal val wire: String, val label: String) {
    ALBUM("album", "Album"),
    ARTIST("artist", "Artist"),
    PLAYLIST("playlist", "Playlist"),
    SONG("track", "Song"),
    RADIO("radio", "Radio");

    /** Whether it holds other items to browse, or just plays. */
    val opens get() = this == ALBUM || this == ARTIST || this == PLAYLIST
}

data class MusicItem(
    val kind: MusicKind,
    val id: String,
    val provider: String,
    val uri: String,
    val name: String,
    val sortName: String = name,
    val artist: String? = null,
    val album: String? = null,
    val year: Int? = null,
    val seconds: Int? = null,
    val disc: Int = 0,
    val number: Int = 0,
    val picture: MusicPicture? = null,
)

/** A cover the server can serve in several sizes, or one that lives elsewhere. */
data class MusicPicture(private val base: String, private val sized: Boolean) {
    fun url(size: Int): String = if (sized) "$base?size=$size&fmt=jpg" else base

    companion object {
        const val CARD = 256
        const val LARGE = 512
    }
}

data class MusicPlayer(val id: String, val name: String, val available: Boolean)

internal fun JsonElement?.field(name: String): JsonElement? = (this as? JsonObject)?.get(name)

internal fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull

private fun JsonElement?.number(): Int? = (this as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }

private fun JsonElement?.isTrue(): Boolean = (this as? JsonPrimitive)?.booleanOrNull == true

internal fun JsonElement?.list(): List<JsonElement> = (this as? JsonArray).orEmpty()

internal fun parseMusic(answer: JsonElement, address: HttpUrl): List<MusicItem> = answer.list().mapNotNull { item(it, address) }

private fun item(source: JsonElement, address: HttpUrl): MusicItem? {
    val kind = source.field("media_type").text().let { type -> MusicKind.entries.firstOrNull { it.wire == type } } ?: return null
    val id = source.field("item_id").text() ?: return null
    val provider = source.field("provider").text() ?: return null
    val name = source.field("name").text()?.takeIf { it.isNotBlank() } ?: return null
    val version = source.field("version").text()?.takeIf { it.isNotBlank() }
    val album = source.field("album")
    return MusicItem(
        kind = kind,
        id = id,
        provider = provider,
        uri = source.field("uri").text() ?: "$provider://${kind.wire}/$id",
        name = if (version == null) name else "$name ($version)",
        sortName = source.field("sort_name").text() ?: name,
        artist = source.field("artists").list().mapNotNull { it.field("name").text() }.joinToString(", ").ifEmpty { null },
        album = album.field("name").text(),
        year = source.field("year").number()?.takeIf { it > 0 },
        seconds = source.field("duration").number()?.takeIf { it > 0 },
        disc = source.field("disc_number").number() ?: 0,
        number = source.field("track_number").number() ?: 0,
        picture = picture(source, address) ?: album?.let { picture(it, address) },
    )
}

private fun picture(source: JsonElement, address: HttpUrl): MusicPicture? {
    val images = listOfNotNull(source.field("image")) + source.field("metadata").field("images").list()
    val covers = images.filter { it.field("type").text() == "thumb" } + images
    return covers.firstNotNullOfOrNull { image ->
        val served = image.field("proxy_id").text()
        val path = image.field("path").text().orEmpty()
        when {
            served != null -> MusicPicture(address.newBuilder().addPathSegments("imageproxy/$served").build().toString(), sized = true)
            image.field("remotely_accessible").isTrue() && path.startsWith("http") -> MusicPicture(path, sized = false)
            else -> null
        }
    }
}

internal fun parsePlayers(answer: JsonElement): List<MusicPlayer> = answer.list().mapNotNull { player ->
    val id = player.field("player_id").text() ?: return@mapNotNull null
    val hidden = player.field("enabled").text() == "false" || player.field("hide_in_ui").isTrue() || player.field("needs_setup").isTrue()
    if (hidden || player.field("type").text() in silentPlayers) return@mapNotNull null
    MusicPlayer(id, player.field("name").text() ?: id, player.field("available").isTrue())
}.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
