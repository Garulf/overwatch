package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import androidx.compose.foundation.layout.height
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.ui.PAGE_EDGE
import com.garulf.overwatch.ui.PageBlock
import com.garulf.overwatch.ui.PageBody
import com.garulf.overwatch.ui.PageSection
import com.garulf.overwatch.ui.SummaryAndDetails
import com.garulf.overwatch.ui.rememberPageRestore
import com.garulf.overwatch.ui.pageBackground
import com.garulf.overwatch.ui.InfoItem
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.play.formatRemaining
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.TAB_PILL_GAP
import com.garulf.overwatch.ui.TabPill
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

fun seasonPillTag(ratingKey: String) = "season-$ratingKey"

@Composable
fun ShowPage(
    viewModel: ShowViewModel,
    imageLoader: ImageLoader,
    onOpenPage: (Page) -> Unit,
    now: () -> Long = System::currentTimeMillis,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pageRestore = rememberPageRestore()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }

    val playFocus = remember { FocusRequester() }
    val modals = rememberSplitModalState()
    val ui = remember(state.model) { state.model?.toSplitUi() }
    val restoreFocus = remember { FocusRequester() }
    val rowState = rememberLazyListState()
    var restoreKey by rememberSaveable { mutableStateOf<String?>(null) }
    var focusPlaced by rememberSaveable { mutableStateOf(false) }
    val episodeKeys = state.episodes?.map { it.ratingKey }
    val restorable = restoreKey != null && episodeKeys?.contains(restoreKey) == true
    LaunchedEffect(restorable, episodeKeys != null, state.model != null, restoreKey == null) {
        when {
            restorable -> {
                rowState.scrollToItem(episodeKeys.orEmpty().indexOf(restoreKey).coerceAtLeast(0))
                repeat(FOCUS_ATTEMPTS) {
                    withFrameNanos {}
                    if (restoreFocus.requestFocusIfAttached()) {
                        restoreKey = null
                        focusPlaced = true
                        return@LaunchedEffect
                    }
                }
            }
            restoreKey != null && episodeKeys != null -> {
                restoreKey = null
                focusPlaced = false
            }
            restoreKey == null && !focusPlaced && !pageRestore.pending && state.model != null -> {
                playFocus.requestFocusIfAttached()
                focusPlaced = true
            }
        }
    }

    val firstSeasonFocus = remember { FocusRequester() }
    val firstEpisodeFocus = remember { FocusRequester() }
    var focusWasInSplitRow by remember { mutableStateOf(false) }
    LaunchedEffect(ui == null) {
        if (ui != null || !focusWasInSplitRow) return@LaunchedEffect
        focusWasInSplitRow = false
        if (!state.episodes.isNullOrEmpty()) rowState.scrollToItem(0)
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (firstEpisodeFocus.requestFocusIfAttached() || firstSeasonFocus.requestFocusIfAttached()) return@LaunchedEffect
        }
    }

    val show = state.show
    Box(Modifier.fillMaxSize().pageBackground()) {
        if (show != null) {
            val sections = remember(state.sections, state.rich, show, imageLoader) {
                aboutSection(show, state.rich) + state.sections.map { it.toPageSection(imageLoader, onOpenPage) }
            }
            PageBody(sections, playFocus, pageRestore, firstRowUp = null) { heroHeight ->
                Column {
                    PlexHero(
                        artPath = widePath(show),
                        logoPath = state.clearLogo,
                        title = show.title,
                        kicker = null,
                        imageLoader = imageLoader,
                        modifier = Modifier.height(heroHeight),
                    )
                    Column {
                        Bar(state, ui, viewModel, playFocus, modals, state.seasons?.let(::countedSeasons) ?: show.childCount) { focusWasInSplitRow = true }
                        if (!state.notFound) {
                            // Compose re-enters focus by geometry when the split row vanishes; that landing must not cancel the move below.
                            Column(Modifier.onFocusChanged { if (it.hasFocus && ui != null) focusWasInSplitRow = false }) {
                                Seasons(state, firstSeasonFocus, viewModel::selectSeason)
                                Episodes(state, imageLoader, rowState, restoreKey, restoreFocus, firstEpisodeFocus, now()) {
                                    restoreKey = it.ratingKey
                                    onOpenPage(Page.Details(it.ratingKey))
                                }
                            }
                        }
                    }
                }
            }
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
private fun Bar(state: ShowUiState, ui: SplitButtonUi<PlayOption, PlayAction>?, viewModel: ShowViewModel, playFocus: FocusRequester, modals: SplitModalState, seasonCount: Int?, onFocusIn: () -> Unit) {
    val next = state.nextUp
    PlayBar(ui, state.model?.how, viewModel::play, modals, playFocus, Modifier.onFocusChanged { if (it.hasFocus) onFocusIn() }) {
        InfoItem("SEASONS", seasonCount?.takeIf { it > 0 }?.toString())
        InfoItem("EPISODES", state.show?.leafCount?.takeIf { it > 0 }?.toString())
        if (next != null) InfoItem("NEXT UP", nextUpStat(next))
    }
}

fun nextUpStat(next: PlexItem): String {
    return (listOf(episodeSuffix(next).trim()).filter { it.isNotEmpty() } + listOfNotNull(formatRemaining(next))).joinToString(" · ")
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Seasons(state: ShowUiState, firstFocus: FocusRequester, onSelect: (String) -> Unit) {
    val seasons = state.seasons.orEmpty()
    val selectedFocus = remember { FocusRequester() }
    val pillsState = rememberLazyListState()
    val selectedIndex = seasons.indexOfFirst { it.ratingKey == state.selectedSeason }
    LaunchedEffect(selectedIndex) { if (selectedIndex >= 0) pillsState.scrollToItem(selectedIndex) }
    LazyRow(
        state = pillsState,
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .focusProperties {
                enter = {
                    val visible = pillsState.layoutInfo.visibleItemsInfo.any { it.index == selectedIndex }
                    if (visible) selectedFocus else FocusRequester.Default
                }
            }
            .focusGroup(),
        contentPadding = PaddingValues(horizontal = PAGE_EDGE),
        horizontalArrangement = Arrangement.spacedBy(TAB_PILL_GAP, Alignment.CenterHorizontally),
    ) {
        itemsIndexed(seasons, key = { _, season -> season.ratingKey }) { index, season ->
            val selected = season.ratingKey == state.selectedSeason
            TabPill(
                label = seasonLabel(season),
                selected = selected,
                onClick = { onSelect(season.ratingKey) },
                modifier = Modifier
                    .testTag(seasonPillTag(season.ratingKey))
                    .then(if (selected) Modifier.focusRequester(selectedFocus) else Modifier)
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

@Composable
private fun Episodes(
    state: ShowUiState,
    imageLoader: ImageLoader,
    rowState: androidx.compose.foundation.lazy.LazyListState,
    restoreKey: String?,
    restoreFocus: FocusRequester,
    firstFocus: FocusRequester,
    now: Long,
    onOpen: (PlexItem) -> Unit,
) {
    val episodes = state.episodes ?: return
    LazyRow(
        state = rowState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = PAGE_EDGE, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(episodes, key = { _, episode -> episode.ratingKey }) { index, episode ->
            EpisodeCard(
                episode = episode,
                imageLoader = imageLoader,
                isNew = isNewEpisode(episode, now),
                onClick = { onOpen(episode) },
                modifier = (if (episode.ratingKey == restoreKey) Modifier.focusRequester(restoreFocus) else Modifier)
                    .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
            )
        }
    }
}
