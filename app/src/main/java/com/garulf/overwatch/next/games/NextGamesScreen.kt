package com.garulf.overwatch.next.games

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.GameFilter
import com.garulf.overwatch.games.LibraryGame
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.games.ui.GameCover
import com.garulf.overwatch.games.ui.GamesUiState
import com.garulf.overwatch.games.ui.GamesViewModel
import com.garulf.overwatch.games.ui.SET_UP_STEAM_LABEL
import com.garulf.overwatch.games.ui.SIGNED_OUT_GAMES
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.WAKE_PC_LABEL
import com.garulf.overwatch.games.ui.emptyNote
import com.garulf.overwatch.games.ui.filters
import com.garulf.overwatch.games.ui.formatPlayTime
import com.garulf.overwatch.games.ui.headerNotes
import com.garulf.overwatch.games.ui.hostStripText
import com.garulf.overwatch.games.ui.nativeOnly
import com.garulf.overwatch.games.ui.showsSignedOut
import com.garulf.overwatch.games.ui.showsWakePill
import com.garulf.overwatch.games.ui.tileClick
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.home.AppBackdrop
import com.garulf.overwatch.home.BackdropSource
import com.garulf.overwatch.next.home.gameLight
import com.garulf.overwatch.next.section.CardLook
import com.garulf.overwatch.next.section.CardPlaces
import com.garulf.overwatch.next.section.CardSection
import com.garulf.overwatch.next.section.SectionInfo
import com.garulf.overwatch.next.section.SectionLayout
import com.garulf.overwatch.next.section.SectionNav
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.section.SectionView
import com.garulf.overwatch.next.section.SetupState
import com.garulf.overwatch.next.section.moreRow
import com.garulf.overwatch.next.section.rememberViewChoice
import com.garulf.overwatch.next.section.searchRow
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.NextCard
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.RailOption
import com.garulf.overwatch.next.ui.RailRow
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.ui.formatStatDate
import java.time.Instant
import java.time.ZoneId

internal data class GameTile(val game: LibraryGame) : CardEntry {
    override val key get() = game.key
}

@Composable
fun NextGamesScreen(
    viewModel: GamesViewModel,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    overlayOpen: Boolean,
    onShellEvent: (ShellEvent) -> Unit,
    onOpenPage: (Page) -> Unit,
    onSetUpSteam: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.onPause() }
    }
    val nav = remember { SectionNav(MenuItem.GAMES) }
    val places = rememberSaveable(saver = CardPlaces.Saver) { CardPlaces() }
    val view = remember(state) { gamesView(state) }
    val choice = rememberViewChoice(view.id)
    val show = { filter: GameFilter ->
        if (filter == state.filter) {
            choice.forget()
            nav.focusContent()
        } else {
            choice.expect { it == filter }
            places.at(filter.name).startOver()
            viewModel.setFilter(filter)
            nav.hold()
        }
    }
    val links = nav.links(onShellEvent)
    val signedOut = showsSignedOut(state.games, state.steam, state.host)
    val rows = if (signedOut) listOf(searchRow(links), moreRow(emptyList(), links)) else listOfNotNull(
        searchRow(links),
        RailRow(
            "browse", NextGlyph.BROWSE, "Browse",
            value = state.filter.nextLabel,
            options = state.filters.map { filter -> RailOption(filter.nextLabel, checked = filter == state.filter) { show(filter) } },
        ),
        RailRow("wake", NextGlyph.POWER, WAKE_PC_LABEL) {
            nav.focusContent()
            viewModel.wakePc()
        }.takeIf { showsWakePill(state.host, state.canWake) },
        RailRow("steam", NextGlyph.GAMES, SET_UP_STEAM_LABEL, onClick = onSetUpSteam).takeIf { state.nativeOnly },
        moreRow(emptyList(), links),
    )
    NextScreen {
        CardSection(
            section = MenuItem.GAMES,
            view = view,
            isCurrent = { it.id == view.id && choice.hasArrived(view.id) },
            nav = nav,
            places = places,
            shell = SectionShell(overlayOpen, onShellEvent, sceneLoader),
            setup = if (signedOut) SetupState(SIGNED_OUT_GAMES, SET_UP_STEAM_LABEL, onSetUpSteam) else null,
            note = gamesNote(state),
            rows = rows,
            look = CardLook<GameTile>(
                layout = { SectionLayout.POSTERS },
                letters = { shown -> if (shown.id == GameFilter.RECENT) emptyList() else shown.entries.orEmpty().map { it.game.title } },
                art = { gameTileLight(it.game, state.hostId) },
                click = { tile -> Modifier.tileClick(TileItem(tile.game), onClick = { onOpenPage(pageFor(tile.game)) }) },
                card = { tile, layout, focused, modifier ->
                    NextCard(layout.shape ?: NextShape.POSTER, tile.game.title, null, focused, modifier, labelled = true) {
                        GameCover(tile.game, state.hostId, imageLoader)
                    }
                },
                info = { SectionInfo(it.game.title, steamLogo(it.game), gameFacts(it.game, Instant.now(), ZoneId.systemDefault()), plot = "", imageLoader) },
            ),
        )
    }
}

internal val GameFilter.nextLabel: String
    get() = when (this) {
        GameFilter.ALL -> "All games"
        GameFilter.INSTALLED -> "Installed"
        GameFilter.STREAMS -> "Streams from PC"
        GameFilter.RECENT -> "Last two weeks"
        GameFilter.FAVORITES -> "Favorites"
        GameFilter.HIDDEN -> "Hidden"
    }

private fun gamesView(state: GamesUiState) = SectionView(
    id = state.filter,
    place = state.filter.name,
    title = state.filter.nextLabel,
    entries = state.games?.map(::GameTile),
    message = state.emptyNote().orEmpty(),
    count = state.games?.let { if (it.size == 1) "1 game" else "${it.size} games" },
)

/** What needs saying first, else how the gaming PC is doing. */
internal fun gamesNote(state: GamesUiState): String? =
    headerNotes(state.steam, state.total, state.message).lastOrNull()
        ?: hostStripText(state.host, state.hostName, state.hostAppTitles::get).takeIf { state.host != HostState.NotSetUp }

private fun pageFor(game: LibraryGame): Page = when (game) {
    is NativeGame -> Page.AndroidGame(game.app.packageName)
    is GameEntry -> Page.Game(game.key)
}

private fun gameTileLight(game: LibraryGame, hostId: String?): BackdropSource? = when (game) {
    is NativeGame -> AppBackdrop(game.app)
    is GameEntry -> gameLight(game, hostId.orEmpty())
}

internal fun gameFacts(game: LibraryGame, now: Instant, zone: ZoneId): List<String> {
    val source = when {
        game is NativeGame -> "On this TV"
        (game as? GameEntry)?.target is StreamTarget.PerGame -> "Streams from PC"
        else -> null
    }
    return playFacts(game, now, zone) + listOfNotNull(source)
}

internal fun playFacts(game: LibraryGame, now: Instant, zone: ZoneId): List<String> {
    val played = when (game) {
        is NativeGame -> game.lastPlayedAt
        is GameEntry -> game.steam?.lastPlayedAt
    }
    return listOfNotNull(
        (game as? GameEntry)?.steam?.playtimeForeverMin?.let(::formatPlayTime),
        played?.let { "Played ${dateInSentence(it, now, zone)}" },
    )
}

/** "Today" and "Yesterday" lose their capital mid-line; month names keep theirs. */
internal fun dateInSentence(epochMs: Long, now: Instant, zone: ZoneId): String =
    formatStatDate(epochMs, now, zone).let { date -> if (date.any(Char::isDigit)) date else date.lowercase() }
