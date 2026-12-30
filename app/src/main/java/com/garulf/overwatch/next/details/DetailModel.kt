package com.garulf.overwatch.next.details

import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.home.BackdropSource
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.CardRow
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.episodeNumber
import com.garulf.overwatch.next.ui.richFacts
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.PlexStream
import com.garulf.overwatch.plex.StreamKind
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayButtonModel
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlayRow
import com.garulf.overwatch.plex.player.playbackTime
import com.garulf.overwatch.plex.ui.DetailsSection
import com.garulf.overwatch.plex.ui.PersonCard
import com.garulf.overwatch.plex.ui.formatReleaseDate
import com.garulf.overwatch.plex.ui.selectedAudioId
import com.garulf.overwatch.plex.ui.selectedSubtitleId
import com.garulf.overwatch.plex.ui.showDetailRows
import com.garulf.overwatch.plex.ui.subtitleOptions

internal const val PLAY_KEY = "play"
internal const val PANEL_KEY = "panel"
internal const val MORE_KEY = "more"
internal const val AUDIO_KEY = "audio"
internal const val SUBTITLES_KEY = "subtitles"
internal const val SEASONS_ROW = "seasons"
internal const val EPISODES_ROW = "episodes"

private const val PANEL_GROUPS = 3
private const val TOKEN_GAP = "   "
private val showPanelRows = listOf("Network", "First aired", "Ratings")

/** Something to press: a pill, or a line of the More menu. One with [choices] opens them instead of running. */
internal class DetailAction(
    val key: String,
    val label: String,
    val value: String? = null,
    val checked: Boolean = false,
    val choices: List<DetailAction> = emptyList(),
    val run: () -> Unit = {},
)

internal class DetailCommands(
    val play: () -> Unit,
    val pick: (PlayOption) -> Unit,
    val act: (PlayAction) -> Unit,
    val chooseStreams: (audio: Long?, subtitle: Long?) -> Unit = { _, _ -> },
)

internal class PlayControls(val pills: List<DetailAction> = emptyList(), val more: List<DetailAction> = emptyList())

internal class DetailPanel(val title: String, val groups: List<Pair<String, String>>)

internal sealed interface DetailCard : CardEntry {
    data class Person(val person: PersonCard) : DetailCard {
        override val key get() = person.key
    }

    data class Title(val item: PlexItem) : DetailCard {
        override val key get() = item.ratingKey
    }

    data class Game(val game: GameEntry, val hostId: String?) : DetailCard {
        override val key get() = game.key
    }
}

internal data class DetailCardRow(
    override val key: String,
    override val heading: String,
    override val entries: List<DetailCard>,
    override val shape: NextShape,
) : CardRow<DetailCard>

/** How long something runs and where it would start, for the time it would end. */
internal data class Showing(val durationMs: Long?, val fromMs: Long, val speed: Float = 1f)

/** Everything a page about one title puts on screen. */
internal data class DetailContent(
    val title: String,
    /** What the image loader draws in place of the title. */
    val logo: Any?,
    /** The picture that lights the page. */
    val scene: BackdropSource?,
    val subtitle: String?,
    val facts: List<String>,
    /** Quieter than the facts, after them. */
    val asides: List<String> = emptyList(),
    val plot: String?,
    val genres: List<String>,
    /** False while a logo may still arrive to replace the title. */
    val settled: Boolean,
    /** False until it is known which pills the page has. */
    val ready: Boolean,
    val pills: List<DetailAction>,
    val more: List<DetailAction>,
    val panel: DetailPanel?,
    val rows: List<DetailCardRow>,
    val showing: Showing? = null,
    /** The card a row starts on, by row. */
    val startCards: Map<String, String> = emptyMap(),
)

internal fun playControls(
    model: PlayButtonModel,
    resumeAtMs: Long?,
    streams: List<PlexStream>,
    commands: DetailCommands,
): PlayControls {
    val picks = model.rows.filterIsInstance<PlayRow.Pick>()
    val appIsDefault = model.default == PlayOption.PLEX_APP
    val label = when {
        appIsDefault -> picks.firstOrNull { it.option == PlayOption.PLEX_APP }?.label ?: model.label
        model.resuming && resumeAtMs != null -> "${model.label} from ${playbackTime(resumeAtMs)}"
        else -> model.label
    }
    val (inMenu, onPage) = picks.filter { it.option != model.default }
        .partition { appIsDefault || it.option == PlayOption.PLEX_APP }
    val action = { pick: PlayRow.Pick -> DetailAction(pick.option.name, pick.label) { commands.pick(pick.option) } }
    return PlayControls(
        pills = listOf(DetailAction(PLAY_KEY, label, run = commands.play)) + onPage.map(action),
        more = inMenu.map(action) + streamActions(streams, commands) +
            model.rows.filterIsInstance<PlayRow.Action>()
                .filter { it.action != PlayAction.AUDIO_SUBTITLES }
                .map { row -> DetailAction(row.action.name, row.label) { commands.act(row.action) } },
    )
}

private fun streamActions(streams: List<PlexStream>, commands: DetailCommands): List<DetailAction> {
    val audio = streams.filter { it.kind == StreamKind.AUDIO }
    val subtitles = streams.filter { it.kind == StreamKind.SUBTITLE }
    val currentAudio = selectedAudioId(audio)
    val currentSubtitle = selectedSubtitleId(subtitles)
    return listOfNotNull(
        streamAction(AUDIO_KEY, "Audio", audio.map { it.id to it.label }, currentAudio) {
            commands.chooseStreams(it, currentSubtitle)
        }.takeIf { audio.size > 1 },
        streamAction(SUBTITLES_KEY, "Subtitles", subtitleOptions(subtitles), currentSubtitle) {
            commands.chooseStreams(currentAudio, it)
        }.takeIf { subtitles.isNotEmpty() },
    )
}

private fun streamAction(
    key: String,
    label: String,
    options: List<Pair<Long?, String>>,
    current: Long?,
    choose: (Long?) -> Unit,
) = DetailAction(
    key = key,
    label = label,
    value = options.firstOrNull { it.first == current }?.second,
    choices = options.map { (id, name) -> DetailAction("$key-$id", name, checked = id == current) { choose(id) } },
)

internal fun titleFacts(item: PlexItem, detail: PlexDetail?, rich: PlexRichDetail?): List<String> {
    val aired = rich?.releaseDate.takeIf { item.kind == PlexKind.EPISODE }
    return listOfNotNull(formatReleaseDate(aired)) +
        richFacts(item, rich, detail?.item?.resolution, rich?.contentRating).filter { it != item.episodeNumber }
}

internal fun mediaPanel(rich: PlexRichDetail?, streams: List<PlexStream>): DetailPanel? {
    val audio = streams.labels(StreamKind.AUDIO) ?: rich?.audio
    val groups = listOfNotNull(
        rich?.video?.let { "Video" to it.replace(" · ", TOKEN_GAP) },
        audio?.let { "Audio" to it },
        streams.labels(StreamKind.SUBTITLE)?.let { "Subtitles" to it },
    )
    return if (groups.isEmpty()) null else DetailPanel("Media details", groups)
}

private fun List<PlexStream>.labels(kind: StreamKind): String? =
    filter { it.kind == kind }.sortedByDescending { it.selected }.map { it.label }.distinct().joinToString(TOKEN_GAP).ifEmpty { null }

internal fun showPanel(rich: PlexRichDetail?): DetailPanel? {
    val groups = showDetailRows(rich).filter { it.label in showPanelRows }.take(PANEL_GROUPS).map { it.label to it.value }
    return if (groups.isEmpty()) null else DetailPanel("Show details", groups)
}

internal fun cardRow(section: DetailsSection): DetailCardRow = when (section) {
    is DetailsSection.People ->
        DetailCardRow(section.key, section.title, section.people.map(DetailCard::Person), NextShape.PERSON)
    is DetailsSection.Posters -> titleRow(section.key, section.title, section.items)
}

internal fun titleRow(key: String, heading: String, items: List<PlexItem>) = DetailCardRow(
    key = key,
    heading = heading,
    entries = items.map(DetailCard::Title),
    shape = if (items.all { it.kind == PlexKind.EPISODE }) NextShape.LANDSCAPE else NextShape.POSTER,
)

/** Rows keep their cards by key, so nothing may appear twice in one. */
internal fun List<DetailsSection>.cardRows(): List<DetailCardRow> =
    map(::cardRow).map { row -> row.copy(entries = row.entries.distinctBy { it.key }) }.filter { it.entries.isNotEmpty() }

internal fun seasonTitle(season: PlexItem): String =
    if ((season.index ?: 0) == 0) "Specials" else "Season ${season.index}"

internal fun counted(count: Int, noun: String) = if (count == 1) "1 $noun" else "$count ${noun}s"
