package com.garulf.overwatch.games.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.GameFilter
import com.garulf.overwatch.ui.RestorePoint
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.FilterPill
import com.garulf.overwatch.ui.gridMetrics
import com.garulf.overwatch.ui.isFirstColumn
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.time.Instant
import java.time.ZoneId

const val SIGNED_OUT_GAMES = "Connect Steam to see your games here."
const val SET_UP_STEAM_LABEL = "Set up Steam"
const val SET_UP_STEAM_TAG = "games-set-up-steam"
const val WAKE_PC_TAG = "games-wake-pc"

private const val FOCUS_ATTEMPTS = 20
private val CAPSULE_TARGET_WIDTH = 120.dp
private val SCREEN_EDGE = 27.dp
private val STRIP_HEIGHT = 28.dp

@Composable
fun GamesScreen(
    viewModel: GamesViewModel,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
    onSetUpSteam: () -> Unit,
    now: () -> Instant = Instant::now,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.onPause() }
    }
    if (showsSignedOut(state.games, state.steam, state.host)) {
        SignedOut(onSetUpSteam, onOpenMenu)
        return
    }
    Games(state, viewModel, imageLoader, overlayOpen, onOpenMenu, onOpenPage, now)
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
    now: () -> Instant,
) {
    val games = state.games.orEmpty()
    val restorePoint = rememberSaveable(saver = RestorePoint.Saver) { RestorePoint(null) }
    val focusedGame = remember { mutableStateOf<GameEntry?>(null) }
    var lastFocusedKey by remember { mutableStateOf<String?>(null) }
    val restoreFocus = remember { FocusRequester() }
    val pillFocus = remember { FocusRequester() }
    val wakeFocus = remember { FocusRequester() }
    val gridEntry = remember { FocusRequester() }
    val overlayOpenNow by rememberUpdatedState(overlayOpen)
    var screenHasFocus by remember { mutableStateOf(false) }
    val keys = remember(games) { games.mapTo(HashSet()) { it.key } }
    val target = remember(games, keys) { restorePoint.id?.takeIf { it in keys } ?: games.firstOrNull()?.key }
    val hasTarget = target != null
    val keepPlace = { restorePoint.id = lastFocusedKey }
    val openMenu = { keepPlace(); onOpenMenu() }
    val wakeShown = showsWakePill(state.host, state.canWake)
    val gridEmpty by rememberUpdatedState(games.isEmpty())
    val focusPastWakePill = { if (gridEmpty || !gridEntry.requestFocusIfAttached()) pillFocus.requestFocusIfAttached() }
    val wakeShownNow by rememberUpdatedState(wakeShown)
    var wakeHeldFocus by remember { mutableStateOf(false) }

    LaunchedEffect(state.filter) { focusedGame.value = null }

    LaunchedEffect(wakeShown) {
        if (wakeShown || !wakeHeldFocus) return@LaunchedEffect
        wakeHeldFocus = false
        withFrameNanos {}
        focusPastWakePill()
    }

    LaunchedEffect(hasTarget) {
        if (!hasTarget) return@LaunchedEffect
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (overlayOpenNow || screenHasFocus || restoreFocus.requestFocusIfAttached()) return@LaunchedEffect
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val grid = remember(maxWidth) { gridMetrics(maxWidth - SCREEN_EDGE * 2, CAPSULE_TARGET_WIDTH, GAME_ASPECT) }
        Column(
            Modifier
                .fillMaxSize()
                .onFocusChanged { screenHasFocus = it.hasFocus }
                .focusRestorer { if (hasTarget) restoreFocus else FocusRequester.Default }
                .focusGroup(),
        ) {
            Header(
                state = state,
                onFilter = viewModel::setFilter,
                onWake = {
                    // The pill unmounts once the host reads Waking, so move focus off it first.
                    focusPastWakePill()
                    viewModel.wakePc()
                },
                onOpenMenu = openMenu,
                onWakeFocus = { focused -> if (focused || wakeShownNow) wakeHeldFocus = focused },
                focused = focusedGame,
                now = now,
                pillFocus = pillFocus,
                wakeFocus = wakeFocus,
                gridEntry = gridEntry,
            )
            LazyVerticalGrid(
                state = rememberLazyGridState(),
                columns = GridCells.Fixed(grid.columns),
                contentPadding = PaddingValues(start = SCREEN_EDGE, end = SCREEN_EDGE, top = 8.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(grid.horizontalGap),
                verticalArrangement = Arrangement.spacedBy(grid.verticalGap),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(gridEntry)
                    .focusRestorer { if (hasTarget) restoreFocus else FocusRequester.Default }
                    .focusGroup(),
            ) {
                itemsIndexed(games, key = { _, game -> game.key }) { index, game ->
                    val upTarget = if (index == 0 && wakeShown) wakeFocus else pillFocus
                    GameCard(
                        entry = game,
                        width = grid.itemWidth,
                        hostId = state.hostId,
                        imageLoader = imageLoader,
                        onClick = { restorePoint.id = game.key; onOpenPage(Page.Game(game.key)) },
                        onFocused = {
                            lastFocusedKey = game.key
                            focusedGame.value = game
                        },
                        modifier = Modifier
                            .then(if (game.key == target) Modifier.focusRequester(restoreFocus) else Modifier)
                            .then(if (index < grid.columns) Modifier.focusProperties { up = upTarget } else Modifier)
                            .onPreviewKeyEvent { consumeLeft(it, openMenu.takeIf { isFirstColumn(index, grid.columns) }) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(
    state: GamesUiState,
    onFilter: (GameFilter) -> Unit,
    onWake: () -> Unit,
    onOpenMenu: () -> Unit,
    onWakeFocus: (Boolean) -> Unit,
    focused: State<GameEntry?>,
    now: () -> Instant,
    pillFocus: FocusRequester,
    wakeFocus: FocusRequester,
    gridEntry: FocusRequester,
) {
    val notes = headerNotes(state.steam, state.total, state.message)
    Column(Modifier.padding(start = SCREEN_EDGE, end = SCREEN_EDGE, top = 24.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(text = "Games", color = OverwatchColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                state.total?.let { Text(text = gameCountLabel(it), color = OverwatchColors.Muted, fontSize = 10.sp) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GameFilter.entries.forEachIndexed { index, option ->
                    val selected = option == state.filter
                    FilterPill(
                        label = option.label,
                        selected = selected,
                        onClick = { onFilter(option) },
                        count = state.counts[option],
                        onLeft = onOpenMenu.takeIf { index == 0 },
                        modifier = Modifier
                            .then(if (selected) Modifier.focusRequester(pillFocus) else Modifier)
                            .focusProperties { down = gridEntry },
                    )
                }
            }
        }
        notes.forEach { Text(text = it, color = OverwatchColors.Muted, fontSize = 9.sp, modifier = Modifier.padding(top = 2.dp)) }
        Row(Modifier.fillMaxWidth().heightIn(min = STRIP_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
            HostStrip(
                state = state.host,
                hostName = state.hostName,
                canWake = state.canWake,
                titleOf = state.hostAppTitles::get,
                onWake = onWake,
                wakeModifier = Modifier
                    .testTag(WAKE_PC_TAG)
                    .focusRequester(wakeFocus)
                    .focusProperties {
                        up = pillFocus
                        down = gridEntry
                    }
                    .onFocusChanged { onWakeFocus(it.isFocused) }
                    .onPreviewKeyEvent { consumeLeft(it, onOpenMenu) },
            )
            FocusedInfo(focused, now, Modifier.weight(1f))
        }
    }
}

@Composable
private fun FocusedInfo(focused: State<GameEntry?>, now: () -> Instant, modifier: Modifier) {
    val entry = focused.value
    val stat = remember(entry, now) { entry?.let { gameStatLine(it.steam, now(), ZoneId.systemDefault()) } }
    Row(modifier, horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        if (entry == null) return@Row
        Text(
            text = entry.title,
            color = OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false),
        )
        stat?.let {
            Text(
                text = it,
                color = OverwatchColors.Soft.copy(alpha = 0.62f),
                fontSize = 8.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.1.sp,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp),
            )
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
        Modifier.fillMaxSize(),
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
