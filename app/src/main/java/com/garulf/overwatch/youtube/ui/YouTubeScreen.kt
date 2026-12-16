package com.garulf.overwatch.youtube.ui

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
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.ui.RestorePoint
import com.garulf.overwatch.ui.consumeLeft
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
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.youtube.VideoFilter
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.itemKey

const val ADD_CHANNELS_COPY = "Turn on YouTube recommendations in Settings or add channels to see their uploads."
const val ADD_CHANNELS_LABEL = "Add channels"
const val ADD_CHANNELS_TAG = "youtube-add-channels"
const val YOUTUBE_SETTINGS_TAG = "youtube-settings"

private const val FOCUS_ATTEMPTS = 20
private val VIDEO_CARD_WIDTH = 197.dp

@Composable
fun YouTubeScreen(
    viewModel: YouTubeViewModel,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onAddChannels: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.onPause() }
    }
    FooterScreenHints(BrowseFooterHints) {
        Videos(state, viewModel, imageLoader, overlayOpen, onOpenMenu, onAddChannels)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Videos(
    state: YouTubeUiState,
    viewModel: YouTubeViewModel,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onSettings: () -> Unit,
) {
    val cards = if (state.needsSetup) emptyList() else state.cards.orEmpty()
    val restorePoint = rememberSaveable(saver = RestorePoint.Saver) { RestorePoint(null) }
    var lastFocusedKey by remember { mutableStateOf<String?>(null) }
    val restoreFocus = remember { FocusRequester() }
    val sectionFocus = remember { FocusRequester() }
    val filterFocus = remember { FocusRequester() }
    val actionFocus = remember { FocusRequester() }
    val pillFocus = if (state.subscriptions) filterFocus else sectionFocus
    val emptyFocus = if (state.needsSetup) actionFocus else pillFocus
    val gridEntry = remember { FocusRequester() }
    val gridState = key(state.section, state.filter) { rememberLazyGridState() }
    var screenHasFocus by remember { mutableStateOf(false) }
    var userMoved by remember { mutableStateOf(false) }
    val targetIndex = remember(cards, restorePoint.id) {
        cards.indexOfFirst { it.video.itemKey == restorePoint.id }.coerceAtLeast(0)
    }
    val target = cards.getOrNull(targetIndex)?.video?.itemKey
    val hasTarget = target != null
    val openMenu = { restorePoint.id = lastFocusedKey; onOpenMenu() }

    val listingLoaded = state.cards != null || (state.subscriptions && state.status != YouTubeStatus.Loading)
    LaunchedEffect(target, targetIndex, listingLoaded, emptyFocus, screenHasFocus, overlayOpen) {
        if (overlayOpen) return@LaunchedEffect
        var scrolled = false
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (userMoved && screenHasFocus) return@LaunchedEffect
            val landed = when {
                listingLoaded && hasTarget -> {
                    if (!scrolled && gridState.layoutInfo.visibleItemsInfo.none { it.key == target }) {
                        gridState.scrollToItem(targetIndex)
                        scrolled = true
                        return@repeat
                    }
                    restoreFocus.requestFocusIfAttached()
                }
                state.needsSetup -> actionFocus.requestFocusIfAttached()
                else -> screenHasFocus || pillFocus.requestFocusIfAttached()
            }
            if (landed) return@LaunchedEffect
        }
        if (!gridEntry.requestFocusIfAttached()) emptyFocus.requestFocusIfAttached()
    }

    BoxWithConstraints(Modifier.fillMaxSize().libraryBackground()) {
        val grid = remember(maxWidth) { gridMetrics(maxWidth - LIBRARY_EDGE * 2, VIDEO_CARD_WIDTH) }
        Column(
            Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) userMoved = true; false }
                .onFocusChanged { screenHasFocus = it.hasFocus }
                .focusRestorer { if (hasTarget) restoreFocus else emptyFocus }
                .focusGroup(),
        ) {
            LibraryTabs(
                tabs = YouTubeSection.entries,
                selected = state.section,
                label = { it.label },
                onSelect = { userMoved = true; viewModel.setSection(it) },
                onOpenMenu = openMenu,
                pillModifier = { option ->
                    Modifier
                        .testTag(sectionTag(option))
                        .then(if (option == state.section) Modifier.focusRequester(sectionFocus) else Modifier)
                        .focusProperties {
                            down = when {
                                state.needsSetup -> actionFocus
                                state.subscriptions -> filterFocus
                                hasTarget -> gridEntry
                                else -> FocusRequester.Cancel
                            }
                        }
                },
            )
            if (state.needsSetup) {
                SetupPrompt(
                    subscriptions = state.subscriptions,
                    text = youtubeEmptyText(state).orEmpty(),
                    focus = actionFocus,
                    topFocus = sectionFocus,
                    onSettings = onSettings,
                    onOpenMenu = openMenu,
                )
                return@Column
            }
            if (state.subscriptions) {
                LibraryTabs(
                    tabs = state.filters,
                    selected = state.filter,
                    label = { it.label },
                    onSelect = viewModel::setFilter,
                    onOpenMenu = openMenu,
                    count = { state.counts[it] ?: 0 },
                    pillModifier = { option ->
                        Modifier
                            .testTag(pillTag(option))
                            .then(if (option == state.filter) Modifier.focusRequester(filterFocus) else Modifier)
                            .focusProperties {
                                up = sectionFocus
                                down = if (hasTarget) gridEntry else FocusRequester.Cancel
                            }
                    },
                )
            }
            listOfNotNull(state.note, state.message).forEach { LibraryNote(it) }
            youtubeEmptyText(state)?.let { EmptyText(it) }
            TabContent(
                state = VideoTab(state.section, state.filter, cards, gridState),
                key = { it.section.ordinal * VideoFilter.entries.size + it.filter.ordinal },
                order = { it },
                modifier = Modifier.fillMaxWidth(),
            ) { tab, active ->
                LazyVerticalGrid(
                    state = tab.gridState,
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
                    itemsIndexed(tab.cards, key = { _, card -> card.video.itemKey }, contentType = { _, _ -> "video" }) { index, card ->
                        val key = card.video.itemKey
                        VideoCard(
                            card = card,
                            width = grid.itemWidth,
                            imageLoader = imageLoader,
                            onClick = {
                                restorePoint.id = key
                                userMoved = false
                                viewModel.play(card.video, card.resumeAtMs)
                            },
                            onFocused = { lastFocusedKey = key },
                            modifier = Modifier
                                .footerHints(FooterHint.ok(if (card.resumeAtMs > 0) "Resume" else "Play"))
                                .then(if (active && key == target) Modifier.focusRequester(restoreFocus) else Modifier)
                                .then(if (index < grid.columns) Modifier.focusProperties { up = pillFocus } else Modifier)
                                .onPreviewKeyEvent { consumeLeft(it, openMenu.takeIf { isFirstColumn(index, grid.columns) }) },
                        )
                    }
                }
            }
        }
    }
}

private data class VideoTab(
    val section: YouTubeSection,
    val filter: VideoFilter,
    val cards: List<VideoCardUi>,
    val gridState: LazyGridState,
)

@Composable
private fun EmptyText(text: String) {
    Text(
        text = text,
        color = OverwatchColors.Muted,
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(start = LIBRARY_EDGE, end = LIBRARY_EDGE, top = LIBRARY_GRID_TOP),
    )
}

fun pillTag(filter: VideoFilter) = "youtube-pill-${filter.name}"
fun sectionTag(section: YouTubeSection) = "youtube-section-${section.name}"

@Composable
private fun SetupPrompt(
    subscriptions: Boolean,
    text: String,
    focus: FocusRequester,
    topFocus: FocusRequester,
    onSettings: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = LIBRARY_EDGE),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(text = text, color = OverwatchColors.Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
        var focused by remember { mutableStateOf(false) }
        Text(
            text = if (subscriptions) ADD_CHANNELS_LABEL else "YouTube settings",
            color = if (focused) OverwatchColors.Background else OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .testTag(if (subscriptions) ADD_CHANNELS_TAG else YOUTUBE_SETTINGS_TAG)
                .focusRequester(focus)
                .focusProperties { up = topFocus }
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { consumeLeft(it, onOpenMenu) }
                .background(if (focused) OverwatchColors.Text else OverwatchColors.Accent, RoundedCornerShape(50))
                .clickable(interactionSource = null, indication = null, onClick = onSettings)
                .padding(horizontal = 16.dp, vertical = 7.dp),
        )
    }
}
