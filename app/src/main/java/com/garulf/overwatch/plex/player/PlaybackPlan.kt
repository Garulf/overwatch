package com.garulf.overwatch.plex.player

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexMarker
import com.garulf.overwatch.plex.PlexPart
import com.garulf.overwatch.plex.PlexVersion
import com.garulf.overwatch.plex.StreamKind
import com.garulf.overwatch.plex.play.episodeNumbers
import java.util.Locale

internal enum class Quality(val label: String, val bitrate: Int, val resolution: String) {
    ORIGINAL("Original", 0, ""),
    FULL_HD("1080p · 8 Mbps", 8000, "1920x1080"),
    HD("720p · 4 Mbps", 4000, "1280x720"),
    SD("480p · 2 Mbps", 2000, "854x480"),
}

internal data class PartPosition(val index: Int, val startMs: Long, val offsetMs: Long)

internal fun PlexVersion.locate(positionMs: Long): PartPosition {
    var start = 0L
    for ((index, part) in parts.withIndex()) {
        val duration = part.durationMs
        if (duration == null || positionMs < start + duration || index == parts.lastIndex) {
            return PartPosition(index, start, (positionMs - start).coerceIn(0, duration ?: Long.MAX_VALUE))
        }
        start += duration
    }
    error("No playable parts")
}

internal fun PlexItem.resumePosition(fromStart: Boolean): Long =
    if (fromStart || viewOffsetMs < 0 || viewOffsetMs >= (durationMs ?: Long.MAX_VALUE)) 0 else viewOffsetMs

internal val PlexItem.videoTitle: String
    get() = if (kind == PlexKind.EPISODE) listOfNotNull(grandparentTitle, episodeNumbers(this).joinToString(" "), title)
        .filter(String::isNotBlank).joinToString(" · ") else title

internal data class StreamChoice(val audio: Long?, val subtitles: Long)

internal fun PlexPart.selection(): StreamChoice {
    val audio = tracks.filter { it.kind == StreamKind.AUDIO }
    val subtitles = tracks.firstOrNull { it.kind == StreamKind.SUBTITLE && it.selected }
    return StreamChoice((audio.firstOrNull { it.selected } ?: audio.firstOrNull())?.id, subtitles?.id ?: 0)
}

internal fun List<PlexMarker>.activeSkip(positionMs: Long) = firstOrNull {
    it.type in listOf("intro", "credits") && positionMs in it.startMs until it.endMs
}

internal fun List<PlexMarker>.inFinalCredits(positionMs: Long, durationMs: Long): Boolean {
    val credits = lastOrNull { it.type == SKIP_CREDITS } ?: return false
    // Plex and the player can round the end of the file differently. Leave room for post-credit scenes.
    return positionMs in credits.startMs until durationMs && kotlin.math.abs(credits.endMs - durationMs) <= 1_000L
}

internal fun playbackTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    val minutes = seconds / 60
    return if (minutes < 60) String.format(Locale.ROOT, "%d:%02d", minutes, seconds % 60)
    else String.format(Locale.ROOT, "%d:%02d:%02d", minutes / 60, minutes % 60, seconds % 60)
}

internal suspend fun followingEpisode(item: PlexItem, children: suspend (String) -> List<PlexItem>): PlexItem? {
    if (item.kind != PlexKind.EPISODE) return null
    val season = item.parentRatingKey ?: return null
    val series = item.grandparentRatingKey ?: return null
    suspend fun episodes(key: String) = children(key).filter {
        it.kind == PlexKind.EPISODE && it.parentRatingKey == key && it.grandparentRatingKey == series
    }.sortedBy { it.index }
    val current = episodes(season)
    val index = current.indexOfFirst { it.ratingKey == item.ratingKey }
    if (index < 0) return null
    current.getOrNull(index + 1)?.let { return it }
    val number = item.parentIndex?.takeIf { it > 0 } ?: return null
    val later = children(series).filter {
        it.kind == PlexKind.SEASON && (it.index ?: 0) > number
    }.sortedBy { it.index }
    for (next in later) episodes(next.ratingKey).firstOrNull()?.let { return it }
    return null
}
