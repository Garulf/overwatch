package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.PageBody
import com.garulf.overwatch.ui.SummaryAndDetails
import com.garulf.overwatch.ui.rememberPageRestore
import com.garulf.overwatch.ui.pageBackground
import com.garulf.overwatch.ui.InfoItem
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.formatStatDuration
import com.garulf.overwatch.plex.play.formatStatTimeLeft
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.ui.requestFocusIfAttached
import java.time.Instant
import java.time.ZoneId
import com.garulf.overwatch.ui.split.SplitModalState
import com.garulf.overwatch.ui.split.SplitButtonUi
import com.garulf.overwatch.ui.split.PlayBar
import com.garulf.overwatch.ui.split.SplitModalLayer
import com.garulf.overwatch.ui.split.SplitRow
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.ui.split.rememberSplitModalState
import com.garulf.overwatch.plex.play.PLEX_CHOICES_TITLE

@Composable
fun DetailsPage(
    viewModel: DetailsViewModel,
    imageLoader: ImageLoader,
    onOpenPage: (Page) -> Unit = {},
    now: () -> Instant = Instant::now,
) {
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
    var revealed by remember(state.item?.ratingKey) { mutableStateOf(false) }
    val item = if (revealed) state.item else state.item?.displayItem()
    val hidden = item !== state.item
    val show = item?.parentShowPage()
    val ui = remember(state.model, show) {
        state.model?.toSplitUi()?.let { button ->
            if (show == null) button else button.copy(rows = button.rows + SplitRow.Action(PlayAction.GO_TO_SHOW, "Go to show"))
        }
    }
    val restore = rememberPageRestore()

    LaunchedEffect(state.model != null) { if (state.model != null && !restore.pending) playFocus.requestFocusIfAttached() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }

    Box(Modifier.fillMaxSize().pageBackground()) {
        if (item != null) {
            val sections = remember(state.sections, imageLoader) { state.sections.map { it.toPageSection(imageLoader, onOpenPage) } }
            val rows = remember(state.rich, item.kind) {
                if (item.kind == PlexKind.EPISODE) episodeDetailRows(state.rich) else movieDetailRows(state.rich)
            }
            PageBody(sections, playFocus, restore) { heroModifier ->
                PlexHero(
                    artPath = widePath(item),
                    logoPath = state.detail?.clearLogo,
                    title = titleOf(item),
                    kicker = kicker(item),
                    imageLoader = imageLoader,
                    modifier = heroModifier,
                )
                Bar(state, ui, viewModel, playFocus, modals, now)
                if (hidden) {
                    com.garulf.overwatch.ui.PillButton("Reveal episode details", { revealed = true })
                } else SummaryAndDetails(item.summary, state.rich?.tagline, rows)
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
            MessageBar(state.message, Modifier.align(Alignment.BottomEnd))
        }
        SplitModalLayer(
            ui = ui,
            choicesTitle = PLEX_CHOICES_TITLE,
            itemTitle = item?.title,
            modals = modals,
            onPick = viewModel::pick,
            onAction = { action ->
                when (action) {
                    PlayAction.GO_TO_SHOW -> show?.let(onOpenPage)
                    PlayAction.AUDIO_SUBTITLES -> pickingStreams = true
                    else -> viewModel.runAction(action)
                }
            },
        )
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

internal fun PlexItem.parentShowPage(): Page.Show? {
    if (kind != PlexKind.EPISODE) return null
    val key = grandparentRatingKey ?: return null
    if (key == ratingKey || key == parentRatingKey || (key.toLongOrNull() ?: 0) <= 0) return null
    return Page.Show(key)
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
    ui: SplitButtonUi<PlayOption, PlayAction>?,
    viewModel: DetailsViewModel,
    playFocus: FocusRequester,
    modals: SplitModalState,
    now: () -> Instant,
) {
    val item = state.item ?: return
    PlayBar(ui, state.model?.how, viewModel::play, modals, playFocus) {
        val offset = if (state.model?.default == PlayOption.FROM_START) 0L else item.viewOffsetMs
        val end = com.garulf.overwatch.plex.play.finishTime(item.durationMs, offset)
        if (end != null) InfoItem("ENDS AT", end)
        else InfoItem("LAST WATCHED", formatStatDate(item.lastViewedAt, now(), ZoneId.systemDefault()))
        if (offset > 0) {
            InfoItem("TIME LEFT", formatStatTimeLeft(item))
        } else {
            InfoItem("DURATION", formatStatDuration(item.durationMs))
        }
    }
}
