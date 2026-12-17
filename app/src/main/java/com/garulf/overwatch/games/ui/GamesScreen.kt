package com.garulf.overwatch.games.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.ui.TabPill
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.LibraryGame
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.GameFilter
import com.garulf.overwatch.ui.RestorePoint
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.LIBRARY_CAPSULE_WIDTH
import com.garulf.overwatch.ui.LIBRARY_EDGE
import com.garulf.overwatch.ui.LIBRARY_GRID_BOTTOM
import com.garulf.overwatch.ui.LIBRARY_GRID_TOP
import com.garulf.overwatch.ui.LibraryNote
import com.garulf.overwatch.ui.LibraryTabs
import com.garulf.overwatch.ui.TabContent
import com.garulf.overwatch.ui.gridMetrics
import com.garulf.overwatch.ui.libraryBackground
import com.garulf.overwatch.ui.isFirstColumn
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.footer.BrowseFooterHints
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.theme.OverwatchColors

const val SIGNED_OUT_GAMES = "Connect Steam to see your games here."
const val SET_UP_STEAM_LABEL = "Set up Steam"
const val SET_UP_STEAM_TAG = "games-set-up-steam"
const val WAKE_PC_TAG = "games-wake-pc"

private const val FOCUS_ATTEMPTS = 20

@Composable
fun GamesScreen(
    viewModel: GamesViewModel,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
    onSetUpSteam: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.onPause() }
    }
    FooterScreenHints(BrowseFooterHints) {
        if (showsSignedOut(state.games, state.steam, state.host)) {
            SignedOut(onSetUpSteam, onOpenMenu)
        } else {
            Games(state, viewModel, imageLoader, overlayOpen, onOpenMenu, onOpenPage, onSetUpSteam)
        }
    }
}

private data class GamesTab(val filter: GameFilter, val games: List<LibraryGame>)

private val GamesUiState.awaitingLibrary: Boolean
    get() = games == null && when (steam) {
        SteamStatus.Loading -> true
        SteamStatus.NotSetUp -> host == HostState.Checking || host == HostState.Waking
        else -> false
    }

private fun GamesUiState.emptyNote(): String? = when {
    !games.isNullOrEmpty() -> null
    awaitingLibrary -> "Loading games…"
    filter == GameFilter.INSTALLED -> "No Android games available for this profile."
    filter == GameFilter.STREAMS -> "No games available to stream from your PC."
    filter == GameFilter.RECENT -> "No games played in the last two weeks."
    GameFilter.HIDDEN in counts -> "Choose Hidden to see your hidden games."
    steam == SteamStatus.Unreachable -> "Couldn't reach Steam."
    steam == SteamStatus.Private || steam == SteamStatus.KeyRejected -> null
    else -> "No games available for this profile."
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Games(
    state: GamesUiState,
    viewModel: GamesViewModel,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
    onSetUpSteam: () -> Unit,
) {
    val games = state.games.orEmpty()
    val nativeOnly = state.steam == SteamStatus.NotSetUp && state.host == HostState.NotSetUp &&
        state.counts.getOrDefault(GameFilter.INSTALLED, 0) > 0 && state.total == state.counts[GameFilter.INSTALLED]
    val tabs = GameFilter.entries.filter {
        when {
            it.optional -> it in state.counts
            it == GameFilter.STREAMS -> !nativeOnly || state.filter == it
            else -> true
        }
    }
    val compact = tabs.any { it.optional }
    val restorePoint = rememberSaveable(saver = RestorePoint.Saver) { RestorePoint(null) }
    var lastFocusedKey by remember { mutableStateOf<String?>(null) }
    val restoreFocus = remember { FocusRequester() }
    val pillFocus = remember { FocusRequester() }
    val gridEntry = remember { FocusRequester() }
    var screenHasFocus by remember { mutableStateOf(false) }
    val keys = remember(games) { games.mapTo(HashSet()) { it.key } }
    val target = remember(games, keys) { restorePoint.id?.takeIf { it in keys } ?: games.firstOrNull()?.key }
    val hasTarget = target != null
    val downFromHeader = if (hasTarget) gridEntry else FocusRequester.Cancel
    val keepPlace = { restorePoint.id = lastFocusedKey }
    val openMenu = { keepPlace(); onOpenMenu() }
    val wakeShown = showsWakePill(state.host, state.canWake)
    val gridEmpty by rememberUpdatedState(games.isEmpty())
    val focusPastWakePill = { if (gridEmpty || !gridEntry.requestFocusIfAttached()) pillFocus.requestFocusIfAttached() }
    val wakeShownNow by rememberUpdatedState(wakeShown)
    var wakeHeldFocus by remember { mutableStateOf(false) }

    LaunchedEffect(wakeShown) {
        if (wakeShown || !wakeHeldFocus) return@LaunchedEffect
        wakeHeldFocus = false
        withFrameNanos {}
        focusPastWakePill()
    }

    var previousFilter by remember { mutableStateOf(state.filter) }
    LaunchedEffect(keys, state.filter, state.awaitingLibrary, overlayOpen) {
        if (overlayOpen || state.awaitingLibrary) return@LaunchedEffect
        val tabRemoved = previousFilter.optional && previousFilter !in state.counts
        previousFilter = state.filter
        val focus = if (hasTarget && !tabRemoved) restoreFocus else pillFocus
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if ((screenHasFocus && !tabRemoved) || focus.requestFocusIfAttached()) return@LaunchedEffect
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().libraryBackground()) {
        val grid = remember(maxWidth) { gridMetrics(maxWidth - LIBRARY_EDGE * 2, LIBRARY_CAPSULE_WIDTH) }
        Column(
            Modifier
                .fillMaxSize()
                .onFocusChanged { screenHasFocus = it.hasFocus }
                .focusRestorer { if (hasTarget) restoreFocus else pillFocus }
                .focusGroup(),
        ) {
            LibraryTabs(
                tabs = tabs,
                selected = state.filter,
                label = {
                    when {
                        compact && it == GameFilter.RECENT -> "LAST 2 WEEKS"
                        compact && it == GameFilter.STREAMS -> "STREAMS"
                        else -> it.label
                    }
                },
                onSelect = viewModel::setFilter,
                onOpenMenu = openMenu,
                count = { state.counts[it] ?: 0 },
                pillModifier = { option ->
                    Modifier
                        .then(if (option == state.filter) Modifier.focusRequester(pillFocus) else Modifier)
                        .focusProperties { down = downFromHeader }
                },
            ) {
                if (nativeOnly) {
                    TabPill(
                        label = SET_UP_STEAM_LABEL,
                        selected = false,
                        onClick = onSetUpSteam,
                        modifier = Modifier.testTag(SET_UP_STEAM_TAG).focusProperties { down = downFromHeader },
                    )
                } else HostStrip(
                    state = state.host,
                    hostName = state.hostName,
                    canWake = state.canWake,
                    titleOf = state.hostAppTitles::get,
                    onWake = {
                        // The pill unmounts once the host reads Waking, so move focus off it first.
                        focusPastWakePill()
                        viewModel.wakePc()
                    },
                    wakeModifier = Modifier
                        .testTag(WAKE_PC_TAG)
                        .focusProperties { down = downFromHeader }
                        .onFocusChanged { if (it.isFocused || wakeShownNow) wakeHeldFocus = it.isFocused },
                )
            }
            headerNotes(state.steam, state.total, state.message).forEach { LibraryNote(it) }
            state.emptyNote()?.let { LibraryNote(it) }
            TabContent(
                state = GamesTab(state.filter, games),
                key = { it.filter },
                order = { it.ordinal },
                modifier = Modifier.fillMaxWidth(),
            ) { tab, active ->
                LazyVerticalGrid(
                    state = rememberLazyGridState(),
                    columns = GridCells.Fixed(grid.columns),
                    contentPadding = PaddingValues(start = LIBRARY_EDGE, end = LIBRARY_EDGE, top = LIBRARY_GRID_TOP, bottom = LIBRARY_GRID_BOTTOM),
                    horizontalArrangement = Arrangement.spacedBy(grid.horizontalGap),
                    verticalArrangement = Arrangement.spacedBy(grid.verticalGap),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (active) Modifier.focusRequester(gridEntry) else Modifier)
                        .focusRestorer { if (hasTarget) restoreFocus else FocusRequester.Default }
                        .focusGroup(),
                ) {
                    itemsIndexed(tab.games, key = { _, game -> game.key }) { index, game ->
                        GameCard(
                            entry = game,
                            width = grid.itemWidth,
                            hostId = state.hostId,
                            imageLoader = imageLoader,
                            onClick = {
                                restorePoint.id = game.key
                                when (game) {
                                    is NativeGame -> onOpenPage(Page.AndroidGame(game.app.packageName))
                                    is GameEntry -> onOpenPage(Page.Game(game.key))
                                }
                            },
                            onFocused = { lastFocusedKey = game.key },
                            modifier = Modifier
                                .then(if (active && game.key == target) Modifier.focusRequester(restoreFocus) else Modifier)
                                .then(if (index < grid.columns) Modifier.focusProperties { up = pillFocus } else Modifier)
                                .onPreviewKeyEvent { consumeLeft(it, openMenu.takeIf { isFirstColumn(index, grid.columns) }) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SignedOut(onSetUpSteam: () -> Unit, onOpenMenu: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        focus.requestFocusIfAttached()
    }
    Column(
        Modifier.fillMaxSize().libraryBackground(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(text = "Games", color = OverwatchColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(text = SIGNED_OUT_GAMES, color = OverwatchColors.Muted, fontSize = 12.sp)
        var focused by remember { mutableStateOf(false) }
        Text(
            text = SET_UP_STEAM_LABEL,
            color = if (focused) OverwatchColors.Background else OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .testTag(SET_UP_STEAM_TAG)
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { consumeLeft(it, onOpenMenu) }
                .background(if (focused) OverwatchColors.Text else OverwatchColors.Accent, RoundedCornerShape(50))
                .clickable(interactionSource = null, indication = null, onClick = onSetUpSteam)
                .padding(horizontal = 16.dp, vertical = 7.dp),
        )
    }
}
