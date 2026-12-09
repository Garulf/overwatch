package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.formatResolution
import com.garulf.overwatch.plex.play.formatRuntime
import com.garulf.overwatch.plex.play.formatTimeLeft
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.shelf.formatLastOpened
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.time.Instant
import java.time.ZoneId

private val HERO_HEIGHT = 320.dp
private val BAR_HEIGHT = 65.dp
private val SUMMARY_COLOR = Color(0xFFB8C2CC)
private val SUMMARY_TOP = 405.dp
private val EDGE = 45.dp

@Composable
fun DetailsPage(viewModel: DetailsViewModel, imageLoader: ImageLoader, now: () -> Instant = Instant::now) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pickingStreams by remember { mutableStateOf(false) }
    val playFocus = remember { FocusRequester() }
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

    Box(Modifier.fillMaxSize().background(OverwatchColors.Slate)) {
        if (item != null) {
            Hero(item, imageLoader)
            Bar(state, viewModel, playFocus, now, onStreams = { pickingStreams = true })
            item.summary?.let { Summary(it) }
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
        val streams = state.detail?.streams
        if (pickingStreams && streams != null) {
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

@Composable
private fun Hero(item: PlexItem, imageLoader: ImageLoader) {
    Box(Modifier.fillMaxWidth().height(HERO_HEIGHT)) {
        AsyncImage(
            model = widePath(item)?.let { PlexArt(it, PlexArtSizes.HERO) },
            contentDescription = null,
            imageLoader = imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.4f to Color.Transparent,
                    1f to OverwatchColors.Slate,
                ),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(start = EDGE, bottom = 35.dp)) {
            kicker(item)?.let {
                Text(it, color = OverwatchColors.StatGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
            Text(
                titleOf(item),
                color = Color.White,
                fontSize = 52.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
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
    now: () -> Instant,
    onStreams: () -> Unit,
) {
    val item = state.item ?: return
    val model = state.model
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
            Column(Modifier.width(150.dp)) {
                SplitPlayButton(
                    model = model,
                    onPlay = viewModel::play,
                    onPick = viewModel::pick,
                    onAction = { action ->
                        if (action == PlayAction.AUDIO_SUBTITLES) onStreams() else viewModel.runAction(action)
                    },
                    modifier = Modifier.focusRequester(playFocus),
                )
                Text(model.how, color = OverwatchColors.Muted, fontSize = 7.5.sp, modifier = Modifier.padding(top = 3.dp))
            }
        }
        Row(Modifier.padding(start = 30.dp), horizontalArrangement = Arrangement.spacedBy(30.dp)) {
            Stat("LAST WATCHED", lastWatched(item, now()))
            if (item.viewOffsetMs > 0) Stat("TIME LEFT", formatTimeLeft(item)) else Stat("RUNTIME", formatRuntime(item.durationMs))
            Stat("SOURCE", "Plex")
            Stat("FORMAT", formatResolution(item.resolution))
        }
    }
}

@Composable
private fun Stat(label: String, value: String?) {
    if (value == null) return
    Column {
        Text(label, color = OverwatchColors.Dim, fontSize = 7.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        Text(value, color = OverwatchColors.Soft, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Summary(text: String) {
    Text(
        text,
        color = SUMMARY_COLOR,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        maxLines = 6,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.offset(x = EDGE, y = SUMMARY_TOP).width(500.dp),
    )
}

@Composable

private fun lastWatched(item: PlexItem, now: Instant): String =
    item.lastViewedAt?.let { formatLastOpened(Instant.ofEpochMilli(it), now, ZoneId.systemDefault()).removePrefix("LAST OPENED ") }
        ?: "NEVER"
