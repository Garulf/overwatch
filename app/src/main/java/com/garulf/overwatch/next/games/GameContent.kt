package com.garulf.overwatch.next.games

import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.LibraryGame
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.gridArt
import com.garulf.overwatch.games.ui.AndroidGameUiState
import com.garulf.overwatch.games.ui.GameSection
import com.garulf.overwatch.games.ui.GameUiState
import com.garulf.overwatch.games.ui.formatPlayTime
import com.garulf.overwatch.games.ui.gameDetailRows
import com.garulf.overwatch.games.ui.hostStripText
import com.garulf.overwatch.games.ui.reviewsText
import com.garulf.overwatch.games.ui.sessionSummary
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.home.AppBackdrop
import com.garulf.overwatch.home.BackdropSource
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.next.details.DetailAction
import com.garulf.overwatch.next.details.DetailCard
import com.garulf.overwatch.next.details.DetailCardRow
import com.garulf.overwatch.next.details.DetailContent
import com.garulf.overwatch.next.details.DetailPanel
import com.garulf.overwatch.next.details.PLAY_KEY
import com.garulf.overwatch.next.details.PlayControls
import com.garulf.overwatch.next.home.gameLight
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.steam.SteamStoreInfo
import com.garulf.overwatch.ui.split.SplitButtonUi
import com.garulf.overwatch.ui.split.SplitRow
import java.time.Instant
import java.time.ZoneId

internal const val STOP_KEY = "stop"
internal const val ARTWORK_KEY = "artwork"

private const val SHOWN_TAGS = 4
private const val PANEL_GROUPS = 5
private val panelRows = listOf("Developer", "Publisher", "Controller", "Franchise")

internal class GameCommands<P, A>(
    val play: () -> Unit,
    val pick: (P) -> Unit,
    val act: (A) -> Unit,
    val stop: () -> Unit,
    val changeArtwork: () -> Unit,
)

/** A game that can't be started has no Play pill; the page says why instead. */
internal fun <P : Any, A : Any> gameControls(ui: SplitButtonUi<P, A>, commands: GameCommands<P, A>): PlayControls {
    val picks = ui.rows.filterIsInstance<SplitRow.Pick<P>>()
    val play = DetailAction(PLAY_KEY, ui.label.asSentence()) { if (ui.enabled) commands.play() }
    val stop = DetailAction(STOP_KEY, "Stop", run = commands.stop)
    val choices = if (picks.size > 1) picks else emptyList()
    return PlayControls(
        pills = listOfNotNull(play.takeIf { ui.default != null }, stop.takeIf { ui.stoppable }),
        more = choices.map { DetailAction(it.option.toString(), it.label, checked = it.option == ui.default) { commands.pick(it.option) } } +
            ui.rows.filterIsInstance<SplitRow.Action<A>>()
                .map { DetailAction(it.action.toString(), it.label.removeSuffix("...")) { commands.act(it.action) } } +
            DetailAction(ARTWORK_KEY, "Change artwork", run = commands.changeArtwork),
    )
}

/** "Wake & Play" as Next writes it. */
private fun String.asSentence() = lowercase().replaceFirstChar(Char::uppercase)

internal fun gameContent(
    state: GameUiState,
    artwork: Map<GridKind, String>,
    controls: PlayControls,
    now: Instant,
    zone: ZoneId,
): DetailContent? {
    val entry = state.entry ?: return null
    val info = state.store
    return DetailContent(
        title = entry.title,
        logo = artwork[GridKind.LOGO] ?: steamLogo(entry) ?: entry.gridArt(GridKind.LOGO),
        scene = artwork.scene() ?: gameLight(entry, state.hostId.orEmpty()),
        subtitle = state.model?.how?.takeIf { state.model.ui.default == null },
        facts = listOfNotNull(
            info?.releasedAt?.let { Instant.ofEpochMilli(it).atZone(zone).year.toString() },
            info?.let(::reviewsText),
            "HDR".takeIf { entry.hostApp?.hdr == true },
        ) + playFacts(entry, now, zone),
        asides = listOfNotNull(
            hostStripText(state.host, state.hostName) { state.runningTitle }.takeIf { state.host != HostState.NotSetUp },
        ),
        plot = info?.description?.takeIf { it.isNotBlank() } ?: sessionSummary(entry, state),
        genres = info?.tags.orEmpty().mapNotNull { state.tagNames[it.tagId] }.take(SHOWN_TAGS),
        settled = true,
        ready = state.model != null,
        pills = controls.pills,
        more = controls.more,
        panel = gamePanel(info, entry, state.lastLaunch, now, zone),
        rows = state.sections.map { it.cardRow(state.hostId) },
    )
}

internal fun androidGameContent(
    state: AndroidGameUiState,
    artwork: Map<GridKind, String>,
    controls: PlayControls,
    now: Instant,
    zone: ZoneId,
): DetailContent? {
    val game = state.game ?: return null
    return DetailContent(
        title = game.title,
        logo = artwork[GridKind.LOGO] ?: game.gridArt(GridKind.LOGO),
        scene = artwork.scene() ?: AppBackdrop(game.app),
        subtitle = null,
        facts = gameFacts(game, now, zone),
        plot = null,
        genres = emptyList(),
        settled = true,
        ready = true,
        pills = controls.pills,
        more = controls.more,
        panel = null,
        rows = emptyList(),
    )
}

internal fun gamePanel(info: SteamStoreInfo?, entry: GameEntry, launch: LaunchStat?, now: Instant, zone: ZoneId): DetailPanel? {
    val rows = gameDetailRows(info, emptyMap(), zone).associate { it.label to it.value }
    val about = panelRows.mapNotNull { label -> rows[label]?.let { label to it } }.distinctBy { it.second }
    val groups = listOfNotNull(
        entry.steam?.playtime2WeeksMin?.let(::formatPlayTime)?.let { "Last two weeks" to it },
        launch?.let { "Started from this TV" to "${times(it.launchCount)}, last ${dateInSentence(it.lastLaunchedAt, now, zone)}" },
    )
    val shown = about.take(PANEL_GROUPS - groups.size) + groups
    return if (shown.isEmpty()) null else DetailPanel("Game details", shown)
}

private fun times(count: Int) = if (count == 1) "Once" else "$count times"

private fun Map<GridKind, String>.scene(): BackdropSource? = this[GridKind.HERO]?.let(::ImageBackdrop)

internal fun steamLogo(game: LibraryGame): SteamArt? = when (game) {
    is NativeGame -> null
    is GameEntry -> game.artAppId?.let { SteamArt(it, SteamArtKind.LOGO) }
}

private fun GameSection.cardRow(hostId: String?) =
    DetailCardRow(key, title, entries.distinctBy { it.key }.map { DetailCard.Game(it, hostId) }, NextShape.POSTER)
