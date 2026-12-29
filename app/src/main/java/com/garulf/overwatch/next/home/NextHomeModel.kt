package com.garulf.overwatch.next.home

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.apps.LaunchableApp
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
import com.garulf.overwatch.home.mediaTitle
import com.garulf.overwatch.next.ui.CARD_LABEL_HEIGHT
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.RatingSource
import com.garulf.overwatch.plex.play.formatStatDuration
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

internal sealed interface NextEntry {
    val key: String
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

    data object AllApps : NextEntry {
        override val key = "all-apps"
        override val title = "All apps"
        override val subtitle: String? = null
    }
}

internal data class NextRow(
    val key: String,
    val heading: String,
    val entries: List<NextEntry>,
    val shape: NextShape = NextShape.LANDSCAPE,
)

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
    describe: (ShelfItem) -> String,
): List<NextRow> {
    val (watching, others) = shelf.partition { it is ResumeShelfEntry || it is MediaShelfEntry }
    fun recents(items: List<ShelfItem>) = items.map { NextEntry.Recent(it, recentSubtitle(it, describe)) }
    val rows = listOf(
        NextRow(CONTINUE_ROW, "Continue watching", recents(watching)),
        NextRow(RECENT_ROW, "Recent", recents(others)),
    ) + band.rows.map { row ->
        val entries = when (row.kind) {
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
    ).joinToString(" · ")
    is VideoShelfEntry -> item.video.channelTitle ?: "YouTube"
    is ShelfEntry, is GameShelfEntry -> describe(item).sentenceCase()
}

private val PlexItem.episodeNumber: String?
    get() = if (kind == PlexKind.EPISODE && parentIndex != null && index != null) "S$parentIndex E$index" else null

private val PlexItem.episodeLabel: String?
    get() = if (kind == PlexKind.EPISODE) listOfNotNull(episodeNumber, title).joinToString(" · ") else null

private val BandCard.details: String
    get() = listOf(subtitle.takeUnless { it.isNotBlank() && title.startsWith(it) }, dateLabel)
        .filterNot { it.isNullOrBlank() }
        .distinct()
        .joinToString(" · ")

internal const val MAX_SLIDES = 5

/** One title the hero features. Exactly one of [item] and [game] is set. */
internal data class HeroSlide(
    val key: String,
    val title: String,
    val summary: String?,
    val art: BackdropSource,
    val item: PlexItem? = null,
    val game: BandCard? = null,
) {
    val canPlay get() = item?.kind == PlexKind.MOVIE || item?.kind == PlexKind.EPISODE
    val playLabel get() = if ((item?.viewOffsetMs ?: 0L) > 0) "Resume" else "Play"
}

internal fun heroSlides(band: HomeBand, shelf: List<ShelfItem>): List<HeroSlide> {
    val featured = band.cards(BandRowKind.WHATS_NEW) + band.cards(BandRowKind.RECOMMENDED)
    val titles = featured.mapNotNull { it.media } + shelf.filterIsInstance<MediaShelfEntry>().map { it.item }
    val media = titles
        .distinctBy { it.grandparentRatingKey ?: it.ratingKey }
        .mapNotNull(::mediaSlide)
    val games = featured.mapNotNull(::gameSlide)
    return (media + games).take(MAX_SLIDES)
}

private fun mediaSlide(item: PlexItem): HeroSlide? {
    val art = widePath(item) ?: return null
    return HeroSlide(
        key = "plex:${item.ratingKey}",
        title = mediaTitle(item),
        summary = item.summary,
        art = ImageBackdrop(PlexArt(art, PlexArtSizes.HERO)),
        item = item,
    )
}

private fun gameSlide(card: BandCard): HeroSlide? {
    val art = card.art as? BandArt.Steam ?: return null
    return HeroSlide(
        key = card.key,
        title = card.title,
        summary = null,
        art = ImageBackdrop(SteamArt(art.appId, SteamArtKind.HERO)),
        game = card,
    )
}

internal fun slideLogo(slide: HeroSlide, detail: PlexDetail?): Any? {
    val steam = slide.game?.art as? BandArt.Steam
    return steam?.let { SteamArt(it.appId, SteamArtKind.LOGO) } ?: detail?.clearLogo?.let { PlexArt(it, PlexArtSizes.LOGO) }
}

private val scoreSources = listOf(RatingSource.IMDB, RatingSource.TMDB)
private val channels = Regex("""\d\.\d""")

/** The facts under the hero's logo, each one shown apart from the next. */
internal fun slideFacts(slide: HeroSlide, detail: PlexDetail?): List<String> {
    val item = slide.item ?: return listOfNotNull(slide.game?.subtitle, slide.game?.dateLabel).filter { it.isNotBlank() }
    val rich = detail?.rich
    val score = scoreSources.firstNotNullOfOrNull { source -> rich?.ratings?.firstOrNull { it.source == source } }
    return listOfNotNull(
        item.episodeNumber ?: item.year?.toString(),
        formatStatDuration(item.durationMs)?.replace(" min", " m"),
        score?.let { String.format(Locale.US, "%.1f/10", it.value) },
        resolutionLabel(detail?.item?.resolution ?: item.resolution),
        rich?.audio?.let { channels.find(it)?.value },
    )
}

private fun resolutionLabel(resolution: String?): String? = when {
    resolution.isNullOrBlank() -> null
    resolution.all(Char::isDigit) -> "${resolution}p"
    else -> resolution.uppercase(Locale.US)
}

/** What lights the room while [entry] has focus. */
internal fun entryArt(entry: NextEntry?, hostId: String): BackdropSource? = when (entry) {
    is NextEntry.Recent -> shelfArt(entry.item, hostId)
    is NextEntry.Band -> cardArt(entry.card)
    is NextEntry.App -> AppBackdrop(entry.app)
    NextEntry.AllApps, null -> null
}

private fun shelfArt(item: ShelfItem, hostId: String): BackdropSource? = when (item) {
    is ResumeShelfEntry -> item.matched?.let { shelfArt(it, hostId) } ?: AppBackdrop(item.app)
    is ShelfEntry -> AppBackdrop(item.app)
    is MediaShelfEntry -> widePath(item.item)?.let { ImageBackdrop(PlexArt(it, PlexArtSizes.HERO)) }
    is GameShelfEntry -> gameBackdrop(item.entry, hostId)
    is VideoShelfEntry -> ImageBackdrop(YouTubeThumb(item.video.videoId, ThumbKind.WIDE))
}

private fun cardArt(card: BandCard): BackdropSource? {
    val app = (card.target as? BandTarget.App)?.app
    if (app != null) return AppBackdrop(app)
    return when (val art = card.art) {
        is BandArt.Plex -> art.path?.let { ImageBackdrop(PlexArt(it, PlexArtSizes.HERO)) }
        is BandArt.Video -> ImageBackdrop(YouTubeThumb(art.videoId, ThumbKind.WIDE))
        is BandArt.Steam -> ImageBackdrop(SteamArt(art.appId, SteamArtKind.HERO))
    }
}

internal val ROW_HEADING_HEIGHT = 36.dp
internal val ROW_GAP = 12.dp

internal val NextRow.height: Dp get() = ROW_HEADING_HEIGHT + shape.height + CARD_LABEL_HEIGHT

/** Where a row starts, measured from the top of the first one. */
internal fun rowTop(rows: List<NextRow>, index: Int): Dp =
    rows.take(index).fold(0.dp) { top, row -> top + row.height + ROW_GAP }
