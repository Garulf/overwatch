package com.garulf.overwatch.next.home

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.gameBackdrop
import com.garulf.overwatch.home.AppBackdrop
import com.garulf.overwatch.home.BackdropSource
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.home.band.BandArt
import com.garulf.overwatch.home.band.BandCard
import com.garulf.overwatch.home.band.BandRow
import com.garulf.overwatch.home.band.BandRowId
import com.garulf.overwatch.home.band.BandRowKind
import com.garulf.overwatch.home.band.BandTarget
import com.garulf.overwatch.home.band.HomeBand
import com.garulf.overwatch.home.band.ThemedRowId
import com.garulf.overwatch.home.band.gameTile
import com.garulf.overwatch.home.mediaTitle
import com.garulf.overwatch.next.live.LiveTile
import com.garulf.overwatch.next.live.NO_SCHEDULE
import com.garulf.overwatch.next.live.heading
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.CardRow
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.episodeLabel
import com.garulf.overwatch.next.ui.mediaFacts
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.ui.progressOf
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ResumeShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.shelf.VideoShelfEntry
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.YouTubeThumb
import java.util.Locale

private const val FACT_SEPARATOR = " · "

internal sealed interface NextEntry : CardEntry {
    val title: String
    val subtitle: String?
    val progress: Float get() = 0f

    data class Recent(val item: ShelfItem, override val subtitle: String?) : NextEntry {
        override val key get() = item.itemKey
        override val title get() = item.title
        override val progress get() = when (item) {
            is ResumeShelfEntry -> item.progress
            is MediaShelfEntry -> progressOf(item.item)
            else -> 0f
        }
    }

    data class Band(val card: BandCard) : NextEntry {
        override val key get() = card.key
        override val title get() = card.title
        override val subtitle get() = card.details
        override val progress get() = card.media?.let(::progressOf) ?: 0f
    }

    data class App(val app: LaunchableApp) : NextEntry {
        override val key get() = app.packageName
        override val title get() = app.label
        override val subtitle: String? get() = null
    }

    /** [times] says when the programme starts and ends. */
    data class Live(val tile: LiveTile, val nowMs: Long, val times: String?) : NextEntry {
        override val key = "live:${tile.channel.id}"
        override val title get() = tile.now?.heading ?: tile.channel.title
        override val subtitle get() = if (tile.now == null) NO_SCHEDULE else tile.channel.title
        override val progress get() = tile.now?.progress(nowMs) ?: 0f
    }

    data object LiveTv : NextEntry {
        override val key = "live-tv"
        override val title = "Live TV"
        override val subtitle: String? = null
    }

    data object AllApps : NextEntry {
        override val key = "all-apps"
        override val title = "All apps"
        override val subtitle: String? = null
    }
}

internal data class NextRow(
    override val key: String,
    override val heading: String,
    override val entries: List<NextEntry>,
    override val shape: NextShape = NextShape.LANDSCAPE,
) : CardRow<NextEntry>

internal const val CONTINUE_ROW = "continue"
internal const val RECENT_ROW = "recent"
internal val recentRows = setOf(CONTINUE_ROW, RECENT_ROW)

private val BandRowId.shape: NextShape
    get() = when (this) {
        BandRowKind.SAVED_VIEW, BandRowKind.RELEASES, is ThemedRowId -> NextShape.POSTER
        else -> NextShape.LANDSCAPE
    }

/** Home's rows, top to bottom: what was being watched, everything else used lately, then the rows the person chose. */
internal fun nextRows(
    shelf: List<ShelfItem>,
    band: HomeBand,
    apps: List<LaunchableApp>?,
    live: LiveNow? = null,
    describe: (ShelfItem) -> String,
): List<NextRow> {
    val (watching, others) = shelf.partition { it is ResumeShelfEntry || it is MediaShelfEntry }
    fun recents(items: List<ShelfItem>) = items.map { NextEntry.Recent(it, recentSubtitle(it, describe)) }
    val rows = listOf(
        NextRow(CONTINUE_ROW, "Continue watching", recents(watching)),
        NextRow(RECENT_ROW, "Recent", recents(others)),
    ) + band.rows.map { row ->
        val entries = when (row.kind) {
            BandRowKind.LIVE -> live?.entries.orEmpty()
            BandRowKind.APPS -> apps?.map(NextEntry::App)?.plus(NextEntry.AllApps).orEmpty()
            else -> row.cards.map(NextEntry::Band)
        }
        NextRow(row.kind.name, row.sentenceHeading, entries, row.kind.shape)
    }
    return rows.filter { it.entries.isNotEmpty() }
        .ifEmpty { listOf(NextRow(BandRowKind.APPS.name, BandRowKind.APPS.heading, listOf(NextEntry.AllApps))) }
}

private val BandRow.sentenceHeading get() = if (kind is BandRowKind && heading == kind.heading) heading.sentenceCase() else heading

internal fun String.sentenceCase(): String =
    lowercase(Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) }

private val ShelfItem.title: String
    get() = when (this) {
        is ResumeShelfEntry -> card.title
        is ShelfEntry -> app.label
        is MediaShelfEntry -> mediaTitle(item)
        is GameShelfEntry -> entry.title
        is VideoShelfEntry -> video.title
    }

private fun recentSubtitle(item: ShelfItem, describe: (ShelfItem) -> String): String? = when (item) {
    is ResumeShelfEntry -> item.location
    is MediaShelfEntry -> listOfNotNull(
        "New".takeIf { item.tag != null },
        item.item.episodeLabel ?: item.item.year?.toString(),
    ).joinToString(FACT_SEPARATOR)
    is VideoShelfEntry -> item.video.channelTitle ?: "YouTube"
    is ShelfEntry, is GameShelfEntry -> describe(item).sentenceCase()
}

private val BandCard.details: String
    get() = listOf(subtitle.takeUnless { it.isNotBlank() && title.startsWith(it) }, dateLabel)
        .filterNot { it.isNullOrBlank() }
        .distinct()
        .joinToString(FACT_SEPARATOR)

/**
 * One entry the hero features. A Plex title brings its [item], which adds a logo, ratings and a play button.
 * Two episodes of a show, or one game in two rows, have the same [subject].
 */
internal data class HeroSlide(
    val key: String,
    val title: String,
    val summary: String?,
    val art: BackdropSource,
    val entry: NextEntry,
    val subject: Any,
    val item: PlexItem? = null,
    val steamAppId: Int? = null,
) {
    val game = when (entry) {
        is NextEntry.Recent -> (entry.item as? GameShelfEntry)?.let { TileItem(it.entry) }
        is NextEntry.Band -> entry.card.gameTile()
        is NextEntry.App, NextEntry.AllApps, is NextEntry.Live, NextEntry.LiveTv -> null
    }
    val live get() = entry as? NextEntry.Live
    val canPlay get() = game != null || live != null || item?.kind == PlexKind.MOVIE || item?.kind == PlexKind.EPISODE
    val playLabel get() = when {
        live != null -> "Watch"
        (item?.viewOffsetMs ?: 0L) > 0 -> "Resume"
        else -> "Play"
    }
    val detailsLabel get() = if (live != null) "Guide" else "Details"
    val openLabel get() = when {
        item != null -> "Details"
        entry is NextEntry.Recent && entry.item is ResumeShelfEntry -> "Resume"
        art.isVideo -> "Play"
        else -> "Details"
    }
}

private val BackdropSource.isVideo get() = this is ImageBackdrop && model is YouTubeThumb

/** The first entry of each row. One without a picture, or already featured by a row above, gives way to the next. */
internal fun heroSlides(rows: List<NextRow>): List<HeroSlide> {
    val featured = HashSet<Any>()
    return rows.mapNotNull { row ->
        row.entries.firstNotNullOfOrNull { entry -> entrySlide(entry)?.takeIf { featured.add(it.subject) } }
    }
}

private fun entrySlide(entry: NextEntry): HeroSlide? = when (entry) {
    is NextEntry.Recent -> shelfSlide(entry, entry.item)
    is NextEntry.Band -> bandSlide(entry)
    is NextEntry.Live -> liveSlide(entry)
    is NextEntry.App, NextEntry.AllApps, NextEntry.LiveTv -> null
}

private fun liveSlide(entry: NextEntry.Live): HeroSlide? = entry.tile.fullPicture?.let { picture ->
    HeroSlide(entry.key, entry.title, entry.tile.now?.summary, ImageBackdrop(picture), entry, subject = entry.key)
}

private fun shelfSlide(entry: NextEntry.Recent, item: ShelfItem): HeroSlide? = when (item) {
    is ResumeShelfEntry -> item.matched?.let { shelfSlide(entry, it) }?.copy(key = entry.key, title = entry.title, item = null)
    is MediaShelfEntry -> mediaSlide(entry, item.item)
    is GameShelfEntry -> item.entry.artAppId?.let { steamSlide(entry, it) }
    is VideoShelfEntry -> pictureSlide(entry, YouTubeThumb(item.video.videoId, ThumbKind.WIDE))
    is ShelfEntry -> null
}

private fun bandSlide(entry: NextEntry.Band): HeroSlide? {
    val card = entry.card
    if (card.target is BandTarget.Shuffle || card.target is BandTarget.App) return null
    if (card.media != null) return mediaSlide(entry, card.media)
    return when (val art = card.art) {
        is BandArt.Plex -> art.path?.let { pictureSlide(entry, PlexArt(it, PlexArtSizes.HERO)) }
        is BandArt.Video -> pictureSlide(entry, YouTubeThumb(art.videoId, ThumbKind.WIDE))
        is BandArt.Steam -> steamSlide(entry, art.appId)
    }
}

private fun mediaSlide(entry: NextEntry, item: PlexItem): HeroSlide? {
    val art = widePath(item) ?: return null
    return HeroSlide(
        key = "plex:${item.ratingKey}",
        title = mediaTitle(item),
        summary = item.summary,
        art = ImageBackdrop(PlexArt(art, PlexArtSizes.HERO)),
        entry = entry,
        subject = item.grandparentRatingKey ?: item.ratingKey,
        item = item,
    )
}

private fun steamSlide(entry: NextEntry, appId: Int): HeroSlide =
    pictureSlide(entry, SteamArt(appId, SteamArtKind.HERO)).copy(steamAppId = appId)

private fun pictureSlide(entry: NextEntry, picture: Any) = HeroSlide(
    key = entry.key,
    title = entry.title,
    summary = (entry as? NextEntry.Band)?.card?.summary,
    art = ImageBackdrop(picture),
    entry = entry,
    subject = picture,
)

internal fun slideLogo(slide: HeroSlide, detail: PlexDetail?): Any? =
    slide.steamAppId?.let { SteamArt(it, SteamArtKind.LOGO) } ?: detail?.clearLogo?.let { PlexArt(it, PlexArtSizes.LOGO) }

/** The facts under the hero's logo, each one shown apart from the next. */
internal fun slideFacts(slide: HeroSlide, detail: PlexDetail?): List<String> =
    slide.item?.let { mediaFacts(it, detail) }
        ?: slide.live?.facts
        ?: slide.entry.subtitle.orEmpty().split(FACT_SEPARATOR).filter { it.isNotBlank() }

/** What lights the room while [entry] has focus. */
internal fun entryArt(entry: NextEntry?, hostId: String): BackdropSource? = when (entry) {
    is NextEntry.Recent -> shelfArt(entry.item, hostId)
    is NextEntry.Band -> cardArt(entry.card)
    is NextEntry.App -> AppBackdrop(entry.app)
    is NextEntry.Live -> entry.tile.fullPicture?.let(::ImageBackdrop)
    NextEntry.AllApps, NextEntry.LiveTv, null -> null
}

private fun shelfArt(item: ShelfItem, hostId: String): BackdropSource? = when (item) {
    is ResumeShelfEntry -> item.matched?.let { shelfArt(it, hostId) } ?: AppBackdrop(item.app)
    is ShelfEntry -> AppBackdrop(item.app)
    is MediaShelfEntry -> widePath(item.item)?.let { ImageBackdrop(PlexArt(it, PlexArtSizes.HERO)) }
    is GameShelfEntry -> gameLight(item.entry, hostId)
    is VideoShelfEntry -> ImageBackdrop(YouTubeThumb(item.video.videoId, ThumbKind.WIDE))
}

/** Steam's hero has no title on it. The header does, and enlarged behind the rows it would read as a stray logo. */
internal fun gameLight(entry: GameEntry, hostId: String): BackdropSource? =
    entry.artAppId?.let(::steamLight) ?: gameBackdrop(entry, hostId)

internal fun steamLight(appId: Int): BackdropSource = ImageBackdrop(SteamArt(appId, SteamArtKind.HERO))

private fun cardArt(card: BandCard): BackdropSource? {
    val app = (card.target as? BandTarget.App)?.app
    if (app != null) return AppBackdrop(app)
    return when (val art = card.art) {
        is BandArt.Plex -> art.path?.let { ImageBackdrop(PlexArt(it, PlexArtSizes.HERO)) }
        is BandArt.Video -> ImageBackdrop(YouTubeThumb(art.videoId, ThumbKind.WIDE))
        is BandArt.Steam -> steamLight(art.appId)
    }
}
