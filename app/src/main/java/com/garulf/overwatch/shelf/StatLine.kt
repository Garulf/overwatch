package com.garulf.overwatch.shelf

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.play.episodeNumbers
import com.garulf.overwatch.plex.play.formatRemaining
import com.garulf.overwatch.ui.NOT_PLAYED_YET
import com.garulf.overwatch.ui.formatTwoWeeks
import com.garulf.overwatch.ui.relativeTime
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

fun formatLastOpened(lastLaunchedAt: Instant?, now: Instant, zone: ZoneId): String {
    if (lastLaunchedAt == null) return "NOT OPENED YET"
    return "LAST OPENED ${relativeTime(lastLaunchedAt, now, zone)}"
}

fun formatGameStat(entry: GameEntry, lastUsedAt: Long?, now: Instant, zone: ZoneId): String {
    val twoWeeks = entry.steam?.playtime2WeeksMin ?: 0
    return when {
        twoWeeks > 0 -> "LAST TWO WEEKS: ${formatTwoWeeks(twoWeeks)}"
        lastUsedAt != null -> "LAST PLAYED ${relativeTime(Instant.ofEpochMilli(lastUsedAt), now, zone)}"
        else -> NOT_PLAYED_YET
    }
}

fun formatMediaStat(item: PlexItem, tag: String? = null): String {
    return (episodeNumbers(item) + listOfNotNull(tag?.let { "NEW" }, formatRemaining(item))).joinToString(" · ")
}

fun formatVideoStat(entry: VideoShelfEntry, now: Instant, zone: ZoneId): String {
    val channel = entry.video.channelTitle?.takeIf { it.isNotBlank() }?.uppercase(Locale.US)
    if (entry.video.publishedAt <= 0) {
        val lastUse = entry.lastUsedAt.takeIf { it > 0 } ?: return channel ?: "YOUTUBE"
        val action = if (entry.source == VideoShelfEntry.Source.HISTORY) "WATCHED" else "OPENED"
        return "${channel ?: "YOUTUBE"} · $action ${relativeTime(Instant.ofEpochMilli(lastUse), now, zone)}"
    }
    val published = relativeTime(Instant.ofEpochMilli(entry.video.publishedAt), now, zone)
    return listOfNotNull(entry.tag?.let { NEW_UPLOAD_TAG }, channel, published).joinToString(" · ")
}
