package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.ui.pageMenuEdge
import com.garulf.overwatch.ui.PAGE_EDGE
import com.garulf.overwatch.ui.PageBlock
import com.garulf.overwatch.ui.PageBody
import com.garulf.overwatch.ui.PageSection
import com.garulf.overwatch.ui.PillButton
import com.garulf.overwatch.ui.SummaryAndDetails
import com.garulf.overwatch.ui.rememberPageRestore
import com.garulf.overwatch.ui.pageBackground
import com.garulf.overwatch.ui.InfoItem
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.play.formatRemaining
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.plex.play.PLEX_CHOICES_TITLE
import com.garulf.overwatch.ui.split.SplitButtonUi
import com.garulf.overwatch.ui.split.PlayBar
import com.garulf.overwatch.ui.split.SplitModalLayer
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.ui.split.rememberSplitModalState
import com.garulf.overwatch.ui.split.SplitModalState

private const val FOCUS_ATTEMPTS = 20

@Composable
fun ShowPage(
    viewModel: ShowViewModel,
    imageLoader: ImageLoader,
    onOpenPage: (Page) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pageRestore = rememberPageRestore()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }

    val playFocus = remember { FocusRequester() }
    val firstSeasonFocus = remember { FocusRequester() }
    val hasSeasons = !state.seasons.isNullOrEmpty()
    val primaryFocus = if (state.model != null) playFocus else firstSeasonFocus
    val modals = rememberSplitModalState()
    val ui = remember(state.model) { state.model?.toSplitUi() }
    val restoreFocus = remember { FocusRequester() }
    val rowState = rememberLazyListState()
    var restoreKey by rememberSaveable { mutableStateOf<String?>(null) }
    var focusPlaced by rememberSaveable { mutableStateOf(false) }
    val seasonKeys = state.seasons?.map { it.ratingKey }
    val restorable = restoreKey != null && seasonKeys?.contains(restoreKey) == true
    val ready = state.show != null && !state.notFound && (ui != null || !state.refreshing)
    LaunchedEffect(restorable, hasSeasons, primaryFocus, ready, state.refreshing, restoreKey == null) {
        when {
            restorable -> {
                rowState.scrollToItem(seasonKeys.orEmpty().indexOf(restoreKey).coerceAtLeast(0))
                repeat(FOCUS_ATTEMPTS) {
                    withFrameNanos {}
                    if (restoreFocus.requestFocusIfAttached()) {
                        restoreKey = null
                        focusPlaced = true
                        return@LaunchedEffect
                    }
                }
            }
            restoreKey != null && (seasonKeys != null || !state.refreshing) -> {
                restoreKey = null
                focusPlaced = false
            }
            restoreKey == null && !focusPlaced && !pageRestore.pending && ready -> {
                focusPlaced = primaryFocus.requestFocusIfAttached()
            }
        }
    }

    var focusWasInSplitRow by remember { mutableStateOf(false) }
    LaunchedEffect(ui == null) {
        if (ui != null || !focusWasInSplitRow) return@LaunchedEffect
        focusWasInSplitRow = false
        if (!state.seasons.isNullOrEmpty()) rowState.scrollToItem(0)
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (firstSeasonFocus.requestFocusIfAttached()) return@LaunchedEffect
        }
    }

    val show = state.show
    Box(Modifier.fillMaxSize().pageBackground()) {
        if (show != null) {
            val sections = remember(state.sections, state.rich, show, imageLoader, hasSeasons) {
                val about = if (hasSeasons) aboutSection(show, state.rich) else emptyList()
                about + state.sections.map { it.toPageSection(imageLoader, onOpenPage) }
            }
            PageBody(sections, primaryFocus, pageRestore, firstRowUp = null) { heroModifier ->
                PlexHero(
                    artPath = widePath(show),
                    logoPath = state.clearLogo,
                    title = show.title,
                    kicker = null,
                    imageLoader = imageLoader,
                    modifier = heroModifier,
                )
                Column {
                    Bar(
                        state, ui, viewModel, playFocus, modals, firstSeasonFocus,
                        onRetry = {
                            focusPlaced = false
                            viewModel.refresh()
                        },
                        onFocusIn = { focusWasInSplitRow = true },
                    )
                    if (!state.notFound && !hasSeasons) {
                        SummaryAndDetails(show.summary, state.rich?.tagline, showDetailRows(state.rich))
                    } else if (!state.notFound) {
                        // Compose re-enters focus by geometry when the split row vanishes; that landing must not cancel the move below.
                        Column(Modifier.onFocusChanged { if (it.hasFocus && ui != null) focusWasInSplitRow = false }) {
                            Seasons(state, imageLoader, rowState, restoreKey, restoreFocus, firstSeasonFocus) {
                                restoreKey = it.ratingKey
                                onOpenPage(Page.Season(it.ratingKey))
                            }
                        }
                    }
                }
            }
        } else if (state.message == null) {
            BrowseMessage("Loading show…")
        }
        SplitModalLayer(
            ui = ui,
            choicesTitle = PLEX_CHOICES_TITLE,
            itemTitle = show?.title,
            modals = modals,
            onPick = viewModel::pick,
            onAction = viewModel::runAction,
        )
        if (show == null && state.message != null || state.model == null && state.message == TITLE_GONE_MESSAGE) {
            Text(
                state.message.orEmpty(),
                color = Color.White,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            MessageBar(state.message, Modifier.align(Alignment.BottomEnd))
        }
    }
}

@Composable
private fun Bar(
    state: ShowUiState,
    ui: SplitButtonUi<PlayOption, PlayAction>?,
    viewModel: ShowViewModel,
    playFocus: FocusRequester,
    modals: SplitModalState,
    retryFocus: FocusRequester,
    onRetry: () -> Unit,
    onFocusIn: () -> Unit,
) {
    val next = state.nextUp
    val seasonStatus = when {
        state.notFound -> null
        !state.seasons.isNullOrEmpty() -> countedSeasons(state.seasons).takeIf { it > 0 }?.toString()
        state.refreshing -> "Loading…"
        state.seasons == null -> "Couldn't load seasons"
        else -> "No seasons available"
    }
    PlayBar(
        ui, state.model?.how, viewModel::play, modals, playFocus,
        Modifier.onFocusChanged { if (it.hasFocus) onFocusIn() },
        buttons = {
            if (state.seasons.isNullOrEmpty()) {
                if (!state.refreshing && !state.notFound) {
                    PillButton("Try again", onRetry, Modifier.focusRequester(retryFocus))
                }
            } else if (ui != null) {
                ShuffleButton(state.shuffling, viewModel::shuffle)
            }
        },
    ) {
        InfoItem("SEASONS", seasonStatus)
        InfoItem("EPISODES", state.show?.leafCount?.takeIf { it > 0 }?.toString())
        if (next != null) InfoItem("NEXT UP", nextUpStat(next))
    }
}

fun nextUpStat(next: PlexItem): String {
    return (listOf(episodeSuffix(next).trim()).filter { it.isNotEmpty() } + listOfNotNull(formatRemaining(next))).joinToString(" · ")
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Seasons(
    state: ShowUiState,
    imageLoader: ImageLoader,
    rowState: LazyListState,
    restoreKey: String?,
    restoreFocus: FocusRequester,
    firstFocus: FocusRequester,
    onOpen: (PlexItem) -> Unit,
) {
    val seasons = state.seasons ?: return
    val currentFocus = remember { FocusRequester() }
    val currentIndex = seasons.indexOfFirst { it.ratingKey == state.currentSeason }
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .focusProperties {
                enter = { direction ->
                    val vertical = direction == FocusDirection.Down || direction == FocusDirection.Up
                    val visible = rowState.layoutInfo.visibleItemsInfo.any { it.index == currentIndex }
                    if (vertical && visible) currentFocus else FocusRequester.Default
                }
            }
            .focusGroup(),
        contentPadding = PaddingValues(horizontal = PAGE_EDGE, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(seasons, key = { _, season -> season.ratingKey }) { index, season ->
            SeasonCard(
                season = season,
                imageLoader = imageLoader,
                onClick = { onOpen(season) },
                modifier = (if (season.ratingKey == restoreKey) Modifier.focusRequester(restoreFocus) else Modifier)
                    .then(if (index == currentIndex) Modifier.focusRequester(currentFocus) else Modifier)
                    .pageMenuEdge(index == 0)
                    .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
            )
        }
    }
}

private fun aboutSection(show: PlexItem, rich: PlexRichDetail?): List<PageSection> {
    val rows = showDetailRows(rich)
    if (show.summary == null && rich?.tagline == null && rows.isEmpty()) return emptyList()
    return listOf(PageBlock(ABOUT_KEY, "About") { SummaryAndDetails(show.summary, rich?.tagline, rows, top = 0.dp) })
}

const val ABOUT_KEY = "about"

fun seasonLabel(season: PlexItem): String = if ((season.index ?: 0) == 0) "SPECIALS" else "SEASON ${season.index}"
