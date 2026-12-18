package com.garulf.overwatch.home.band

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.household.HouseholdActivity
import com.garulf.overwatch.household.HouseholdCard
import com.garulf.overwatch.household.HouseholdState
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.ui.formatBandDate
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.youtube.YouTubeVideo
import java.time.Instant
import java.time.ZoneId

enum class BandRowKind(val heading: String) {
    WHATS_NEW("What's New"),
    HOUSEHOLD("Household"),
    RECOMMENDED("Recommended"),
}

data class BandRow(val kind: BandRowKind, val cards: List<BandCard>)

sealed interface BandArt {
    data class Plex(val path: String?) : BandArt
    data class Video(val videoId: String) : BandArt
    data class Steam(val appId: Int) : BandArt
    data class Avatar(val profile: Profile) : BandArt
}

sealed interface BandTarget {
    data class Open(val page: Page) : BandTarget
    data class Play(val video: YouTubeVideo, val recommendation: Boolean = false) : BandTarget
    data object Household : BandTarget
}

data class BandCard(
    val key: String,
    val dateLabel: String,
    val title: String,
    val category: String,
    val art: BandArt,
    val target: BandTarget,
    val subtitle: String,
    val summary: String?,
)

/** Home's rows under the Recent shelf, in order. A row with no cards is left out. */
data class HomeBand(
    val rows: List<BandRow>,
    val householdCount: Int,
    val loaded: Boolean = true,
) {
    fun cards(kind: BandRowKind): List<BandCard> = rows.firstOrNull { it.kind == kind }?.cards.orEmpty()
}

/** What the band holds before its sources first answer: no rows yet. */
val LOADING_BAND = HomeBand(rows = emptyList(), householdCount = 0, loaded = false)

private const val DAY_MS = 24 * 60 * 60_000L
private const val NEW_PLEX_DAYS = 7
private const val NEW_VIDEO_DAYS = 3
private const val PER_SOURCE_GROUP_MAX = 2
private const val WHATS_NEW_MAX = 12
private const val RECOMMENDED_MAX = 12
private const val RECOMMENDED_MOVIES_MAX = 8
private const val RECOMMENDED_GAMES_MAX = 4
private const val GAME_MIN_PLAYTIME_MIN = 300
private const val GAME_IDLE_MIN_DAYS = 14
private const val GAME_IDLE_MAX_DAYS = 365
private const val NOTHING_YET = "Nothing yet"
private const val MOVIE_SUBTITLE = "Movie"
private const val SUBTITLE_SEPARATOR = " \u00B7 "

private data class Dated(val at: Long, val card: BandCard, val group: String?)

fun whatsNewCards(recent: List<PlexItem>, videos: List<YouTubeVideo>, now: Long, zone: ZoneId): List<BandCard> {
    val plex = recent.mapNotNull { item ->
        val added = item.addedAt?.takeIf { it >= now - NEW_PLEX_DAYS * DAY_MS } ?: return@mapNotNull null
        Dated(added, newPlexCard(item, formatBandDate(added, now, zone)), item.showGroup())
    }
    val youtube = videos.filter { it.publishedAt >= now - NEW_VIDEO_DAYS * DAY_MS }.map { video ->
        Dated(video.publishedAt, videoCard(video, formatBandDate(video.publishedAt, now, zone)), "channel:${video.channelId.value}")
    }
    return (plex + youtube)
        .sortedByDescending { it.at }
        .let(::capPerGroup)
        .take(WHATS_NEW_MAX)
        .map { it.card }
}

private fun capPerGroup(sorted: List<Dated>): List<Dated> {
    val seen = mutableMapOf<String, Int>()
    return sorted.filter { entry ->
        val group = entry.group ?: return@filter true
        val count = seen.merge(group, 1, Int::plus) ?: 1
        count <= PER_SOURCE_GROUP_MAX
    }
}

private fun PlexItem.showGroup(): String? =
    if (kind == PlexKind.EPISODE) "show:${grandparentRatingKey ?: grandparentTitle ?: ratingKey}" else null

private fun newPlexCard(item: PlexItem, dateLabel: String): BandCard {
    val episode = item.kind == PlexKind.EPISODE
    return BandCard(
        key = "plex:${item.ratingKey}",
        dateLabel = dateLabel,
        title = if (episode) episodeTitle(item) else item.title,
        category = if (episode) "NEW EPISODE" else "NEW TO LIBRARY",
        art = BandArt.Plex(widePath(item)),
        target = BandTarget.Open(plexPage(item)),
        subtitle = if (episode) item.grandparentTitle.orEmpty() else movieSubtitle(item),
        summary = item.summary,
    )
}

private fun movieSubtitle(item: PlexItem): String =
    item.year?.let { "$MOVIE_SUBTITLE$SUBTITLE_SEPARATOR$it" } ?: MOVIE_SUBTITLE

private fun plexPage(item: PlexItem): Page =
    if (item.kind == PlexKind.EPISODE && item.grandparentRatingKey != null) {
        Page.Show(item.grandparentRatingKey)
    } else {
        Page.Details(item.ratingKey)
    }

private fun episodeTitle(item: PlexItem): String {
    val show = item.grandparentTitle ?: item.title
    val code = if (item.parentIndex != null && item.index != null) " S${item.parentIndex} E${item.index}" else ""
    val own = item.title.trim()
    val hasOwnTitle = own.isNotEmpty() && own != "Episode ${item.index}" && item.grandparentTitle != null
    return if (hasOwnTitle) "$show$code: \"$own\"" else "$show$code"
}

private fun videoCard(video: YouTubeVideo, dateLabel: String, recommendation: Boolean = false) = BandCard(
    key = "youtube:${video.videoId}",
    dateLabel = dateLabel,
    title = video.title,
    category = if (recommendation) "YOUTUBE VIDEO" else "NEW VIDEO",
    art = BandArt.Video(video.videoId),
    target = BandTarget.Play(video, recommendation),
    subtitle = video.channelTitle ?: "YouTube",
    summary = null,
)

fun recommendedCards(
    unwatched: List<PlexItem>,
    games: List<GameEntry>,
    now: Long,
    zone: ZoneId,
    previews: List<YouTubeVideo> = emptyList(),
): List<BandCard> {
    val movies = unwatched
        .filter { it.kind == PlexKind.MOVIE && it.viewCount == 0 && it.viewOffsetMs == 0L }
        .mapNotNull { item -> item.addedAt?.takeIf { it < now - NEW_PLEX_DAYS * DAY_MS }?.let { item to it } }
        .sortedByDescending { it.second }
        .take(RECOMMENDED_MOVIES_MAX)
        .map { (item, added) -> unwatchedCard(item, "Added ${formatBandDate(added, now, zone)}") }
    val backToIt = games
        .mapNotNull { game -> game.steam?.let { game to it } }
        .filter { (_, steam) -> steam.isBackToIt(now) }
        .sortedByDescending { it.second.playtimeForeverMin }
        .take(RECOMMENDED_GAMES_MAX)
        .map { (game, steam) -> gameCard(game, steam.appId, steam.lastPlayedAt!!, now, zone) }
    val youtube = previews.distinctBy { it.videoId }.take(RECOMMENDED_MAX)
        .map { videoCard(it, "Recommended", recommendation = true) }
    return interleave(movies, backToIt, youtube).take(RECOMMENDED_MAX)
}

private fun SteamGame.isBackToIt(now: Long): Boolean {
    val played = lastPlayedAt ?: return false
    return playtimeForeverMin >= GAME_MIN_PLAYTIME_MIN &&
        played < now - GAME_IDLE_MIN_DAYS * DAY_MS &&
        played > now - GAME_IDLE_MAX_DAYS * DAY_MS
}

private fun unwatchedCard(item: PlexItem, dateLabel: String) = BandCard(
    key = "plex:${item.ratingKey}",
    dateLabel = dateLabel,
    title = item.title,
    category = "UNWATCHED IN YOUR LIBRARY",
    art = BandArt.Plex(widePath(item)),
    target = BandTarget.Open(Page.Details(item.ratingKey)),
    subtitle = movieSubtitle(item),
    summary = item.summary,
)

private fun gameCard(game: GameEntry, appId: Int, lastPlayedAt: Long, now: Long, zone: ZoneId) = BandCard(
    key = "game:${game.key}",
    dateLabel = "Last played ${formatStatDate(lastPlayedAt, Instant.ofEpochMilli(now), zone)}",
    title = game.title,
    category = "BACK TO IT",
    art = BandArt.Steam(appId),
    target = BandTarget.Open(Page.Game(game.key)),
    subtitle = "Steam",
    summary = null,
)

private fun <T> interleave(vararg sources: List<T>): List<T> = buildList {
    for (i in 0 until sources.maxOf { it.size }) {
        for (source in sources) source.getOrNull(i)?.let(::add)
    }
}

fun householdCards(state: HouseholdState): List<BandCard> =
    state.cards.filterNot { it.you }.map(::householdCard)

private class HouseholdLine(val title: String, val category: String, val art: BandArt, val subtitle: String)

private fun householdCard(card: HouseholdCard): BandCard {
    val profile = card.profile
    val line = when (val activity = card.activity) {
        is HouseholdActivity.Watching -> HouseholdLine(
            title = sessionTitle(activity),
            category = if (activity.session.paused) "PAUSED" else "WATCHING NOW",
            art = activity.session.artPath?.let { BandArt.Plex(it) } ?: BandArt.Avatar(profile),
            subtitle = activity.session.player ?: "Plex",
        )
        is HouseholdActivity.Playing -> HouseholdLine(
            title = activity.presence.game.orEmpty(),
            category = "PLAYING NOW",
            art = activity.presence.appId?.let { BandArt.Steam(it) } ?: BandArt.Avatar(profile),
            subtitle = "Steam",
        )
        is HouseholdActivity.LastHere -> lastHereLine(activity.launch.title, profile)
        null -> nothingYet(profile)
    }
    return BandCard(
        key = "household:${profile.id.value}",
        dateLabel = profile.name,
        title = line.title,
        category = line.category,
        art = line.art,
        target = BandTarget.Household,
        subtitle = line.subtitle,
        summary = null,
    )
}

private fun lastHereLine(title: String?, profile: Profile): HouseholdLine =
    if (title == null) nothingYet(profile) else HouseholdLine(title, "LAST HERE", BandArt.Avatar(profile), "On this TV")

private fun nothingYet(profile: Profile) = HouseholdLine(NOTHING_YET, "", BandArt.Avatar(profile), "")

private fun sessionTitle(watching: HouseholdActivity.Watching): String {
    val session = watching.session
    val code = if (session.season != null && session.episode != null) " S${session.season} E${session.episode}" else ""
    return session.title + code
}

fun householdCount(state: HouseholdState): Int = state.cards.count { card ->
    !card.you && when (val activity = card.activity) {
        is HouseholdActivity.Watching -> !activity.session.paused
        is HouseholdActivity.Playing -> true
        else -> false
    }
}

fun homeBand(
    profileCount: Int,
    whatsNew: List<BandCard>,
    recommended: List<BandCard>,
    household: HouseholdState?,
): HomeBand {
    val householdState = household.takeIf { profileCount >= 2 }
    val rows = listOf(
        BandRow(BandRowKind.WHATS_NEW, whatsNew),
        BandRow(BandRowKind.HOUSEHOLD, householdState?.let(::householdCards).orEmpty()),
        BandRow(BandRowKind.RECOMMENDED, recommended),
    )
    return HomeBand(
        rows = rows.filter { it.cards.isNotEmpty() },
        householdCount = householdState?.let(::householdCount) ?: 0,
    )
}
