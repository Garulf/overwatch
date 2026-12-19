package com.garulf.overwatch.shelf

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.itemKey
import com.garulf.overwatch.plex.ui.isNewEpisode
import com.garulf.overwatch.sync.media.ResumeCard
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.history.HistoryState
import com.garulf.overwatch.youtube.itemKey
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE

sealed interface ShelfItem {
    val itemKey: String
    val lastUsedAt: Long?
}

data class ShelfEntry(val app: LaunchableApp, val lastLaunchedAt: Long?, val pinned: Boolean) : ShelfItem {
    override val itemKey: String get() = app.itemKey
    override val lastUsedAt: Long? get() = lastLaunchedAt
}

data class MediaShelfEntry(val item: PlexItem, override val lastUsedAt: Long, val tag: String?) : ShelfItem {
    override val itemKey: String = item.itemKey
}

data class GameShelfEntry(val entry: GameEntry, override val lastUsedAt: Long) : ShelfItem {
    override val itemKey: String = entry.key
}

data class VideoShelfEntry(
    val video: YouTubeVideo,
    override val lastUsedAt: Long,
    val tag: String?,
    val lastInteractionAt: Long? = null,
    val source: Source = Source.UPLOAD,
) : ShelfItem {
    enum class Source { UPLOAD, HISTORY, PREVIEW }

    override val itemKey: String = video.itemKey
}

internal data class ResumeShelfEntry(
    val card: ResumeCard,
    val app: LaunchableApp,
    val matched: ShelfItem?,
) : ShelfItem {
    override val itemKey = card.itemKey ?: "resume:${card.id}"
    override val lastUsedAt: Long? = null
    val progress: Float get() {
        val duration = card.durationMs?.takeIf { it > 0 } ?: return 0f
        return ((card.positionMs ?: 0L).toFloat() / duration).coerceIn(0f, 1f)
    }
    val location: String get() = when {
        !card.live -> "Last watched in ${card.room}"
        card.playing -> "Playing in ${card.room}"
        else -> "Paused in ${card.room}"
    }
}

internal fun List<ShelfItem>.withResumeCard(
    card: ResumeCard?,
    viewer: String?,
    visibleApps: List<ShelfEntry>,
): List<ShelfItem> {
    if (card == null || card.viewer != viewer) return this
    val app = visibleApps.firstOrNull { it.app.packageName == card.packageName }?.app ?: return this
    val match = firstOrNull { it.itemKey == card.itemKey }
    return listOf(ResumeShelfEntry(card, app, match)) + filterNot { it.itemKey == card.itemKey }
}

const val NEW_EPISODE_TAG = "NEW EPISODE"

enum class AppOrder { A_TO_Z, MOST_USED }

private val byLabel = compareBy<LaunchableApp>({ it.label.lowercase() }, { it.packageName })

fun buildRecentShelf(
    apps: List<LaunchableApp>,
    stats: List<LaunchStat>,
    prefs: List<AppPref>,
    limit: Int = 20,
): List<ShelfEntry> {
    val prefByPackage = prefs.associateBy { it.packageName }
    val lastLaunched = stats.associate { it.itemKey to it.lastLaunchedAt }
    val visible = apps
        .filter { prefByPackage[it.packageName]?.hidden != true }
        .map { app ->
            ShelfEntry(app, lastLaunched[app.itemKey], prefByPackage[app.packageName]?.pinned == true)
        }
    val (pinned, rest) = visible.partition { it.pinned }
    val (launched, unlaunched) = rest.partition { it.lastLaunchedAt != null }
    return (
        pinned.sortedBy { prefByPackage.getValue(it.app.packageName).pinOrder } +
            launched.sortedByDescending { it.lastLaunchedAt } +
            unlaunched.sortedWith(compareBy(byLabel) { it.app })
        ).take(limit)
}

fun mediaShelfEntries(continueItems: List<PlexItem>, stats: List<LaunchStat>, now: Long): List<MediaShelfEntry> {
    val launchedAt = stats.associate { it.itemKey to it.lastLaunchedAt }
    return continueItems.map { item ->
        val showKey = item.grandparentRatingKey?.takeIf { item.kind == PlexKind.EPISODE }?.let { "plex:$it" }
        val used = listOfNotNull(item.lastViewedAt, launchedAt[item.itemKey], showKey?.let(launchedAt::get))
        MediaShelfEntry(
            item = item,
            lastUsedAt = used.maxOrNull() ?: item.addedAt ?: 0L,
            tag = NEW_EPISODE_TAG.takeIf { item.kind == PlexKind.EPISODE && isNewEpisode(item, now) },
        )
    }
}

private const val GAME_WINDOW_MS = 90L * 24 * 60 * 60 * 1000
private const val GAME_LIMIT = 10

fun gameShelfEntries(
    games: List<GameEntry>,
    stats: List<LaunchStat>,
    now: Long,
    limit: Int = GAME_LIMIT,
    include: (GameShelfEntry) -> Boolean = { true },
): List<GameShelfEntry> {
    val launchedAt = stats.associate { it.itemKey to it.lastLaunchedAt }
    return games
        .mapNotNull { game ->
            listOfNotNull(game.steam?.lastPlayedAt, launchedAt[game.key]).maxOrNull()
                ?.takeIf { now - it <= GAME_WINDOW_MS }
                ?.let { GameShelfEntry(game, it) }
        }
        .filter(include)
        .sortedWith(compareByDescending<GameShelfEntry> { it.lastUsedAt }.thenBy { it.itemKey })
        .take(limit)
}

const val NEW_UPLOAD_TAG = "NEW"
const val VIDEO_PUBLISHED_WINDOW_MS = 3L * 24 * 60 * 60 * 1000
const val VIDEO_LAUNCH_WINDOW_MS = 7L * 24 * 60 * 60 * 1000
const val NEW_UPLOAD_MS = 24L * 60 * 60 * 1000

fun videoShelfEntries(
    videos: List<YouTubeVideo>,
    stats: List<LaunchStat>,
    now: Long,
    limit: Int = 5,
    perChannel: Int = 2,
    previews: List<YouTubeVideo> = emptyList(),
    history: HistoryState = HistoryState(),
    include: (VideoShelfEntry) -> Boolean = { true },
): List<VideoShelfEntry> {
    val launchedAt = stats.associate { it.itemKey to it.lastLaunchedAt }
    val uploads = videos.associateBy { it.videoId }
    val watched = history.entries.takeIf { history.enabled }.orEmpty()
        .filter { it.watchedAt > 0 && now - it.watchedAt <= VIDEO_LAUNCH_WINDOW_MS }
        .associateBy { it.video.videoId }
    val suggestions = previews.associateBy { it.videoId }
    val perChannelCount = HashMap<String, Int>()
    return (uploads.keys + watched.keys + suggestions.keys)
        .mapNotNull { id ->
            val upload = uploads[id]
            val saved = watched[id]
            val video = upload ?: saved?.video ?: suggestions.getValue(id)
            val launched = launchedAt[video.itemKey]?.takeIf { it > 0 && now - it <= VIDEO_LAUNCH_WINDOW_MS }
            val interacted = listOfNotNull(launched, saved?.watchedAt).maxOrNull()
            val published = upload?.publishedAt?.takeIf { it > 0 && now - it <= VIDEO_PUBLISHED_WINDOW_MS }
            val used = listOfNotNull(interacted, published).maxOrNull() ?: return@mapNotNull null
            val isNew = launchedAt[video.itemKey] == null && saved == null && published != null && now - published < NEW_UPLOAD_MS
            val source = when {
                upload != null -> VideoShelfEntry.Source.UPLOAD
                saved != null -> VideoShelfEntry.Source.HISTORY
                else -> VideoShelfEntry.Source.PREVIEW
            }
            VideoShelfEntry(video, used, NEW_UPLOAD_TAG.takeIf { isNew }, interacted, source)
        }
        .filter(include)
        .sortedWith(compareByDescending<VideoShelfEntry> { it.lastUsedAt }.thenBy { it.itemKey })
        .filter { it.video.channelId.value.isBlank() || perChannelCount.merge(it.video.channelId.value, 1, Int::plus)!! <= perChannel }
        .take(limit)
}

private val mostRecentFirst = compareByDescending<ShelfItem> { it.lastUsedAt }
    .thenBy { it is ShelfEntry }
    .thenBy { it.itemKey }

/** [shelf] is [buildRecentShelf] output: pinned apps, launched apps by recency, unlaunched apps. */
fun mixShelf(apps: List<ShelfEntry>, others: List<ShelfItem>, limit: Int = 20): List<ShelfItem> {
    val pinned = apps.takeWhile { it.pinned }
    val lastVideo = others.filterIsInstance<VideoShelfEntry>().mapNotNull { it.lastInteractionAt }.maxOrNull()
    val rest = apps.drop(pinned.size).filterNot {
        lastVideo != null && it.app.packageName == YOUTUBE_TV_PACKAGE && (it.lastLaunchedAt ?: 0L) <= lastVideo
    }
    val launched = rest.takeWhile { it.lastLaunchedAt != null }
    val unlaunched = rest.drop(launched.size)
    return (pinned + (launched + others).sortedWith(mostRecentFirst) + unlaunched).take(limit)
}

fun sortApps(
    apps: List<LaunchableApp>,
    stats: List<LaunchStat>,
    prefs: List<AppPref>,
    order: AppOrder,
): List<LaunchableApp> {
    val hidden = prefs.filter { it.hidden }.map { it.packageName }.toSet()
    val visible = apps.filter { it.packageName !in hidden }
    return when (order) {
        AppOrder.A_TO_Z -> visible.sortedWith(byLabel)
        AppOrder.MOST_USED -> {
            val counts = stats.associate { it.itemKey to it.launchCount }
            visible.sortedWith(compareByDescending<LaunchableApp> { counts[it.itemKey] ?: 0 }.then(byLabel))
        }
    }
}
