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

const val ADD_CHANNELS_COPY = "Add YouTube channels to see their new uploads here."
const val ADD_CHANNELS_LABEL = "Add channels"
const val ADD_CHANNELS_TAG = "youtube-add-channels"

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
        onPauseOrDispose {}
    }
    FooterScreenHints(BrowseFooterHints) {
        if (state.status == YouTubeStatus.NotSetUp) {
            NotSetUp(onAddChannels, onOpenMenu)
        } else {
            Uploads(state, viewModel, imageLoader, overlayOpen, onOpenMenu)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Uploads(
    state: YouTubeUiState,
    viewModel: YouTubeViewModel,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
) {
    val cards = state.cards.orEmpty()
    val restorePoint = rememberSaveable(saver = RestorePoint.Saver) { RestorePoint(null) }
    var lastFocusedKey by remember { mutableStateOf<String?>(null) }
    val restoreFocus = remember { FocusRequester() }
    val pillFocus = remember { FocusRequester() }
    val gridEntry = remember { FocusRequester() }
    val overlayOpenNow by rememberUpdatedState(overlayOpen)
    var screenHasFocus by remember { mutableStateOf(false) }
    var userMoved by remember { mutableStateOf(false) }
    val keys = remember(cards) { cards.mapTo(HashSet()) { it.video.itemKey } }
    val target = remember(cards, keys) { restorePoint.id?.takeIf { it in keys } ?: cards.firstOrNull()?.video?.itemKey }
    val hasTarget = target != null
    val openMenu = { restorePoint.id = lastFocusedKey; onOpenMenu() }

    val listingLoaded = state.cards != null || state.status != YouTubeStatus.Loading
    LaunchedEffect(hasTarget, listingLoaded) {
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (overlayOpenNow || userMoved) return@LaunchedEffect
            val landed = if (listingLoaded && hasTarget) {
                restoreFocus.requestFocusIfAttached()
            } else {
                screenHasFocus || pillFocus.requestFocusIfAttached()
            }
            if (landed) return@LaunchedEffect
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().libraryBackground()) {
        val grid = remember(maxWidth) { gridMetrics(maxWidth - LIBRARY_EDGE * 2, VIDEO_CARD_WIDTH) }
        Column(
            Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) userMoved = true; false }
                .onFocusChanged { screenHasFocus = it.hasFocus }
                .focusRestorer { if (hasTarget) restoreFocus else pillFocus }
                .focusGroup(),
        ) {
            LibraryTabs(
                tabs = VideoFilter.entries,
                selected = state.filter,
                label = { it.label },
                onSelect = viewModel::setFilter,
                onOpenMenu = openMenu,
                count = { state.counts[it] ?: 0 },
                pillModifier = { option ->
                    Modifier
                        .testTag(pillTag(option))
                        .then(if (option == state.filter) Modifier.focusRequester(pillFocus) else Modifier)
                        .focusProperties { down = gridEntry }
                },
            )
            listOfNotNull(state.note, state.message).forEach { LibraryNote(it) }
            if (cards.isEmpty()) {
                youtubeEmptyText(state)?.let { EmptyText(it) }
            }
            TabContent(
                state = UploadsTab(state.filter, cards),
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
                    itemsIndexed(tab.cards, key = { _, card -> card.video.itemKey }, contentType = { _, _ -> "video" }) { index, card ->
                        val key = card.video.itemKey
                        VideoCard(
                            card = card,
                            width = grid.itemWidth,
                            imageLoader = imageLoader,
                            onClick = { restorePoint.id = key; viewModel.play(card.video) },
                            onFocused = { lastFocusedKey = key },
                            modifier = Modifier
                                .footerHints(FooterHint.ok("Open"))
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

private data class UploadsTab(val filter: VideoFilter, val cards: List<VideoCardUi>)

@Composable
private fun EmptyText(text: String) {
    Column(Modifier.fillMaxWidth().padding(start = LIBRARY_EDGE, end = LIBRARY_EDGE, top = LIBRARY_GRID_TOP), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = text, color = OverwatchColors.Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
        Text(
            text = YOUTUBE_EXPLAINER,
            color = OverwatchColors.Muted,
            fontSize = 9.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

fun pillTag(filter: VideoFilter) = "youtube-pill-${filter.name}"

@Composable
private fun NotSetUp(onAddChannels: () -> Unit, onOpenMenu: () -> Unit) {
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
        Text(text = "YouTube", color = OverwatchColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(text = ADD_CHANNELS_COPY, color = OverwatchColors.Muted, fontSize = 12.sp)
        var focused by remember { mutableStateOf(false) }
        Text(
            text = ADD_CHANNELS_LABEL,
            color = if (focused) OverwatchColors.Background else OverwatchColors.Text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .testTag(ADD_CHANNELS_TAG)
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { consumeLeft(it, onOpenMenu) }
                .background(if (focused) OverwatchColors.Text else OverwatchColors.Accent, RoundedCornerShape(50))
                .clickable(interactionSource = null, indication = null, onClick = onAddChannels)
                .padding(horizontal = 16.dp, vertical = 7.dp),
        )
    }
}
