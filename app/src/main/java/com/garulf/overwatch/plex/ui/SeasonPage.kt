package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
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
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.play.PLEX_CHOICES_TITLE
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.pageMenuEdge
import com.garulf.overwatch.ui.InfoItem
import com.garulf.overwatch.ui.PAGE_EDGE
import com.garulf.overwatch.ui.PageBlock
import com.garulf.overwatch.ui.PageBody
import com.garulf.overwatch.ui.PageSection
import com.garulf.overwatch.ui.SummaryAndDetails
import com.garulf.overwatch.ui.pageBackground
import com.garulf.overwatch.ui.rememberPageRestore
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.split.PlayBar
import com.garulf.overwatch.ui.split.SplitModalLayer
import com.garulf.overwatch.ui.split.rememberSplitModalState

private const val FOCUS_ATTEMPTS = 20

/** One season of a show: its episodes in a row under the play button, which plays the season's next episode. */
@Composable
fun SeasonPage(
    viewModel: SeasonViewModel,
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

    val nextIndex = episodeKeys?.indexOf(state.nextUp?.ratingKey) ?: -1
    LaunchedEffect(nextIndex) { if (nextIndex > 0 && restoreKey == null) rowState.scrollToItem(nextIndex) }

    val firstEpisodeFocus = remember { FocusRequester() }
    var focusWasInSplitRow by remember { mutableStateOf(false) }
    LaunchedEffect(ui == null) {
        if (ui != null || !focusWasInSplitRow) return@LaunchedEffect
        focusWasInSplitRow = false
        if (!state.episodes.isNullOrEmpty()) rowState.scrollToItem(0)
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (firstEpisodeFocus.requestFocusIfAttached()) return@LaunchedEffect
        }
    }

    val season = state.season
    Box(Modifier.fillMaxSize().pageBackground()) {
        if (season != null) {
            val sections = remember(season) { seasonAbout(season) }
            PageBody(sections, playFocus, pageRestore, firstRowUp = null) { heroModifier ->
                PlexHero(
                    artPath = widePath(season),
                    logoPath = state.clearLogo,
                    title = season.parentTitle ?: season.title,
                    kicker = seasonLabel(season),
                    imageLoader = imageLoader,
                    modifier = heroModifier,
                )
                Column {
                    PlayBar(
                        ui, state.model?.how, viewModel::play, modals, playFocus,
                        Modifier.onFocusChanged { if (it.hasFocus) focusWasInSplitRow = true },
                    ) {
                        InfoItem("EPISODES", state.episodes?.size?.takeIf { it > 0 }?.toString())
                        state.nextUp?.let { InfoItem("NEXT UP", nextUpStat(it)) }
                    }
                    if (!state.notFound) {
                        Column(Modifier.onFocusChanged { if (it.hasFocus && ui != null) focusWasInSplitRow = false }) {
                            Episodes(state.episodes, imageLoader, rowState, restoreKey, restoreFocus, firstEpisodeFocus, now()) {
                                restoreKey = it.ratingKey
                                onOpenPage(Page.Details(it.ratingKey))
                            }
                        }
                    }
                }
            }
        }
        SplitModalLayer(
            ui = ui,
            choicesTitle = PLEX_CHOICES_TITLE,
            itemTitle = season?.let { it.parentTitle ?: it.title },
            modals = modals,
            onPick = viewModel::pick,
            onAction = viewModel::runAction,
        )
        if (season == null && state.message != null || state.model == null && state.message == TITLE_GONE_MESSAGE) {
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

private fun seasonAbout(season: PlexItem): List<PageSection> {
    val summary = season.summary?.takeIf { it.isNotBlank() } ?: return emptyList()
    return listOf(PageBlock(ABOUT_KEY, "About") { SummaryAndDetails(summary, null, emptyList(), top = 0.dp) })
}

@Composable
private fun Episodes(
    episodes: List<PlexItem>?,
    imageLoader: ImageLoader,
    rowState: LazyListState,
    restoreKey: String?,
    restoreFocus: FocusRequester,
    firstFocus: FocusRequester,
    now: Long,
    onOpen: (PlexItem) -> Unit,
) {
    if (episodes == null) return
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
                    .pageMenuEdge(index == 0)
                    .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier),
            )
        }
    }
}
