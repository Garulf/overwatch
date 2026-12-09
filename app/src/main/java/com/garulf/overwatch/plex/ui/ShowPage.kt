package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.play.formatResolution
import com.garulf.overwatch.plex.play.formatRuntime
import com.garulf.overwatch.plex.play.formatTimeLeft
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

private val HERO_HEIGHT = 250.dp
private val BAR_HEIGHT = 65.dp
private val PILLS_TOP = 330.dp
private val EPISODES_TOP = 365.dp
private val EDGE = 45.dp
private const val FOCUS_ATTEMPTS = 20

fun seasonPillTag(ratingKey: String) = "season-$ratingKey"

fun seasonsLabel(count: Int) = if (count == 1) "1 season" else "$count seasons"

@Composable
fun ShowPage(
    viewModel: ShowViewModel,
    imageLoader: ImageLoader,
    onOpenPage: (Page) -> Unit,
    now: () -> Long = System::currentTimeMillis,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }

    val playFocus = remember { FocusRequester() }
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
            restoreKey == null && !focusPlaced && state.model != null -> {
                playFocus.requestFocusIfAttached()
                focusPlaced = true
            }
        }
    }

    val show = state.show
    Box(Modifier.fillMaxSize().background(OverwatchColors.Slate)) {
        if (show != null) {
            Hero(show, state.seasons?.let(::countedSeasons) ?: show.childCount, imageLoader)
            Bar(state, viewModel, playFocus)
            if (!state.notFound) {
                Seasons(state, viewModel::selectSeason)
                Episodes(state, imageLoader, rowState, restoreKey, restoreFocus, now()) {
                    restoreKey = it.ratingKey
                    onOpenPage(Page.Details(it.ratingKey))
                }
            }
        }
        if (show == null && state.message != null || state.model == null && state.message == TITLE_GONE_MESSAGE) {
            Text(
                state.message.orEmpty(),
                color = Color.White,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            MessageBar(state.message, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun Hero(show: PlexItem, seasonCount: Int?, imageLoader: ImageLoader) {
    Box(Modifier.fillMaxWidth().height(HERO_HEIGHT)) {
        AsyncImage(
            model = widePath(show)?.let { PlexArt(it, PlexArtSizes.HERO) },
            contentDescription = null,
            imageLoader = imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.4f to Color.Transparent, 1f to OverwatchColors.Slate),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(start = EDGE, bottom = 20.dp)) {
            Text(
                show.title,
                color = Color.White,
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            seasonCount?.takeIf { it > 0 }?.let {
                Text(seasonsLabel(it), color = OverwatchColors.Soft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Bar(state: ShowUiState, viewModel: ShowViewModel, playFocus: FocusRequester) {
    val model = state.model
    val next = state.nextUp
    Row(
        Modifier
            .offset(y = HERO_HEIGHT)
            .zIndex(1f)
            .fillMaxWidth()
            .height(BAR_HEIGHT)
            .background(OverwatchColors.Deep.copy(alpha = 0.8f))
            .padding(horizontal = EDGE),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (model != null) {
            Column(Modifier.width(190.dp)) {
                SplitPlayButton(
                    model = model,
                    onPlay = viewModel::play,
                    onPick = viewModel::pick,
                    onAction = viewModel::runAction,
                    modifier = Modifier.focusRequester(playFocus),
                )
                Text(model.how, color = OverwatchColors.Muted, fontSize = 7.5.sp, modifier = Modifier.padding(top = 3.dp))
            }
        }
        Row(Modifier.padding(start = 30.dp), horizontalArrangement = Arrangement.spacedBy(30.dp)) {
            Stat("SOURCE", "Plex")
            if (next != null) Stat("NEXT UP", nextUpStat(next))
            Stat("FORMAT", formatResolution(next?.resolution))
        }
    }
}

private fun nextUpStat(next: PlexItem): String {
    val remaining = if (next.viewOffsetMs > 0) formatTimeLeft(next) else formatRuntime(next.durationMs)
    return listOfNotNull(episodeSuffix(next).trim().ifEmpty { null }, remaining).joinToString(" · ")
}

@Composable
private fun Stat(label: String, value: String?) {
    if (value == null) return
    Column {
        Text(label, color = OverwatchColors.Dim, fontSize = 7.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        Text(value, color = OverwatchColors.Soft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Seasons(state: ShowUiState, onSelect: (String) -> Unit) {
    val seasons = state.seasons.orEmpty()
    val selectedFocus = remember { FocusRequester() }
    val pillsState = rememberLazyListState()
    val selectedIndex = seasons.indexOfFirst { it.ratingKey == state.selectedSeason }
    LaunchedEffect(selectedIndex) { if (selectedIndex >= 0) pillsState.scrollToItem(selectedIndex) }
    LazyRow(
        state = pillsState,
        modifier = Modifier
            .offset(y = PILLS_TOP)
            .fillMaxWidth()
            .focusProperties {
                enter = {
                    val visible = pillsState.layoutInfo.visibleItemsInfo.any { it.index == selectedIndex }
                    if (visible) selectedFocus else FocusRequester.Default
                }
            }
            .focusGroup(),
        contentPadding = PaddingValues(horizontal = EDGE),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(seasons, key = { _, season -> season.ratingKey }) { _, season ->
            val selected = season.ratingKey == state.selectedSeason
            SeasonPill(
                label = seasonLabel(season),
                selected = selected,
                onClick = { onSelect(season.ratingKey) },
                modifier = Modifier
                    .testTag(seasonPillTag(season.ratingKey))
                    .then(if (selected) Modifier.focusRequester(selectedFocus) else Modifier),
            )
        }
    }
}

fun seasonLabel(season: PlexItem): String = if ((season.index ?: 0) == 0) "SPECIALS" else "SEASON ${season.index}"

@Composable
private fun SeasonPill(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> OverwatchColors.Text
        selected -> OverwatchColors.Accent
        else -> OverwatchColors.Pill
    }
    Text(
        text = label,
        color = if (focused) OverwatchColors.Background else OverwatchColors.Text,
        fontSize = 9.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.08.sp,
        modifier = modifier
            .background(background, RoundedCornerShape(50))
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    )
}

@Composable
private fun Episodes(
    state: ShowUiState,
    imageLoader: ImageLoader,
    rowState: androidx.compose.foundation.lazy.LazyListState,
    restoreKey: String?,
    restoreFocus: FocusRequester,
    now: Long,
    onOpen: (PlexItem) -> Unit,
) {
    val episodes = state.episodes ?: return
    LazyRow(
        state = rowState,
        modifier = Modifier.offset(y = EPISODES_TOP).fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = EDGE, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(episodes, key = { _, episode -> episode.ratingKey }) { _, episode ->
            EpisodeCard(
                episode = episode,
                imageLoader = imageLoader,
                isNew = isNewEpisode(episode, now),
                onClick = { onOpen(episode) },
                modifier = if (episode.ratingKey == restoreKey) Modifier.focusRequester(restoreFocus) else Modifier,
            )
        }
    }
}
