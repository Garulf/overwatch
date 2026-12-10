package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import com.garulf.overwatch.ui.PAGE_EDGE
import com.garulf.overwatch.ui.PageBackground
import com.garulf.overwatch.ui.StatColumn
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.ui.split.SPLIT_BUTTON_HEIGHT
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.formatStatDuration
import com.garulf.overwatch.plex.play.formatStatTimeLeft
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.time.Instant
import java.time.ZoneId
import androidx.compose.foundation.layout.Spacer
import com.garulf.overwatch.ui.split.GearButton
import com.garulf.overwatch.ui.split.SplitModalState
import com.garulf.overwatch.ui.split.SplitModals
import com.garulf.overwatch.ui.split.rememberSplitModalState
import com.garulf.overwatch.plex.play.PLEX_CHOICES_TITLE
import com.garulf.overwatch.ui.split.actionGroups

private val SUMMARY_COLOR = Color(0xFFB8C2CC)
private val BAR_TOP_PADDING = 14.dp

@Composable
fun DetailsPage(viewModel: DetailsViewModel, imageLoader: ImageLoader, now: () -> Instant = Instant::now) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pickingStreams by remember { mutableStateOf(false) }
    val playFocus = remember { FocusRequester() }
    val modals = rememberSplitModalState()
    val pickerOpen = LocalProfilePickerOpen.current
    LaunchedEffect(pickerOpen) { if (pickerOpen) pickingStreams = false }
    var closedPicker by remember { mutableStateOf(false) }
    LaunchedEffect(closedPicker) {
        if (closedPicker) {
            playFocus.requestFocusIfAttached()
            closedPicker = false
        }
    }
    val item = state.item

    LaunchedEffect(state.model != null) { if (state.model != null) playFocus.requestFocusIfAttached() }
    var firstResume by remember { mutableStateOf(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (firstResume) firstResume = false else viewModel.refresh()
    }

    Box(Modifier.fillMaxSize().background(OverwatchColors.PageTop)) {
        if (item != null) {
            Column(Modifier.fillMaxSize()) {
                PlexHero(
                    artPath = widePath(item),
                    logoPath = state.detail?.clearLogo,
                    title = titleOf(item),
                    kicker = kicker(item),
                    imageLoader = imageLoader,
                )
                Column(Modifier.fillMaxSize().background(PageBackground)) {
                    Bar(state, viewModel, playFocus, modals, now)
                    item.summary?.let { Summary(it) }
                }
            }
        }
        if (state.notFound || (item == null && state.message != null)) {
            Text(
                state.message.orEmpty(),
                color = Color.White,
                fontSize = 14.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            MessageBar(state.message, Modifier.align(Alignment.BottomCenter))
        }
        val model = state.model
        if (item != null && model != null) {
            Box(Modifier.zIndex(3f)) {
                SplitModals(
                    ui = remember(model) { model.toSplitUi() },
                    choicesTitle = PLEX_CHOICES_TITLE,
                    itemTitle = item.title,
                    modals = modals,
                    onPick = viewModel::pick,
                    onAction = { action -> if (action == PlayAction.AUDIO_SUBTITLES) pickingStreams = true else viewModel.runAction(action) },
                )
            }
        }
        val streams = state.detail?.streams
        if (pickingStreams && streams != null && !pickerOpen) {
            AudioSubtitlePicker(
                modifier = Modifier.zIndex(2f),
                streams = streams,
                onChoose = viewModel::chooseStreams,
                onClose = {
                    pickingStreams = false
                    closedPicker = true
                },
            )
        }
    }
}

private fun titleOf(item: PlexItem) = if (item.kind == PlexKind.EPISODE) item.grandparentTitle ?: item.title else item.title

private fun kicker(item: PlexItem): String? = when (item.kind) {
    PlexKind.EPISODE -> {
        val season = item.parentIndex?.let { "S$it" }
        val episode = item.index?.let { "E$it" }
        listOfNotNull(listOfNotNull(season, episode).joinToString(" · ").ifEmpty { null }, "\"${item.title}\"")
            .joinToString(" ")
            .uppercase()
    }
    else -> item.year?.toString()
}

@Composable
private fun Bar(
    state: DetailsUiState,
    viewModel: DetailsViewModel,
    playFocus: FocusRequester,
    modals: SplitModalState,
    now: () -> Instant,
) {
    val item = state.item ?: return
    val model = state.model
    Row(
        Modifier
            .zIndex(1f)
            .fillMaxWidth()
            .padding(start = PAGE_EDGE, end = PAGE_EDGE, top = BAR_TOP_PADDING),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        if (model != null) {
            Column {
                SplitPlayButton(
                    model = model,
                    onPlay = viewModel::play,
                    modals = modals,
                    modifier = Modifier.focusRequester(playFocus),
                )
                Text(model.how, color = OverwatchColors.Muted, fontSize = 8.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Row(
            Modifier.height(SPLIT_BUTTON_HEIGHT),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatColumn("LAST WATCHED", formatStatDate(item.lastViewedAt, now(), ZoneId.systemDefault()))
            if (item.viewOffsetMs > 0) {
                StatColumn("TIME LEFT", formatStatTimeLeft(item))
            } else {
                StatColumn("DURATION", formatStatDuration(item.durationMs))
            }
        }
        if (model != null && model.toSplitUi().actionGroups().isNotEmpty()) {
            Spacer(Modifier.weight(1f))
            GearButton(modals, Modifier.height(SPLIT_BUTTON_HEIGHT))
        }
    }
}

@Composable
private fun Summary(text: String) {
    Text(
        text,
        color = SUMMARY_COLOR,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        maxLines = 6,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = PAGE_EDGE, top = 24.dp).width(520.dp),
    )
}
