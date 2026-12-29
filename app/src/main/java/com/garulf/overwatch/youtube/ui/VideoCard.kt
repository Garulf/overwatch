package com.garulf.overwatch.youtube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.ProgressBar
import com.garulf.overwatch.ui.art.rememberArtGlow
import com.garulf.overwatch.ui.capsuleDecor
import com.garulf.overwatch.ui.capsuleScale
import com.garulf.overwatch.ui.rememberCapsuleFocus
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.watchlater.LocalWatchLater
import com.garulf.overwatch.watchlater.WatchAction
import com.garulf.overwatch.watchlater.watchClick
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.YouTubeThumb
import com.garulf.overwatch.youtube.YouTubeVideo

private const val ART_ASPECT = 16f / 9f
private val PANEL_HEIGHT = 46.dp
private val RING_CLEARANCE = 9.dp

fun videoTag(videoId: String) = "video-$videoId"

@Composable
fun VideoCard(
    card: VideoCardUi,
    width: Dp,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val video = card.video
    val action = rememberVideoOptions(video)
    var focused by remember { mutableStateOf(false) }
    val focus = rememberCapsuleFocus(focused)
    val glow = rememberArtGlow(YouTubeThumb(video.videoId, ThumbKind.CARD), imageLoader, OverwatchColors.Pill, focused && !LocalLowEffects.current)
    Column(
        modifier
            .testTag(videoTag(video.videoId))
            .width(width)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .watchClick(action, onClick, if (card.resumeAtMs > 0) "Resume" else "Play"),
    ) {
        if (card.dateLabel.isNotEmpty()) {
            Text(
                text = card.dateLabel,
                color = OverwatchColors.Muted,
                fontSize = 9.sp,
                maxLines = 1,
                modifier = Modifier.padding(bottom = RING_CLEARANCE),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ART_ASPECT)
                .capsuleScale(focus)
                .capsuleDecor(focus, focused, glow),
        ) {
            VideoThumb(
                videoId = video.videoId,
                kind = ThumbKind.CARD,
                contentDescription = video.title,
                imageLoader = imageLoader,
                modifier = Modifier.fillMaxSize(),
            )
            ProgressBar(card.progress, Modifier.align(Alignment.BottomCenter))
        }
        Column(
            Modifier
                .padding(top = RING_CLEARANCE)
                .fillMaxWidth()
                .height(PANEL_HEIGHT)
                .background(OverwatchColors.PageTop)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        ) {
            Text(
                text = video.title,
                color = OverwatchColors.Text,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            video.channelTitle?.let {
                Text(text = it, color = OverwatchColors.Muted, fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** What holding OK on a video offers: saving it for later, and pinning its channel when that is known. */
@Composable
internal fun rememberVideoOptions(video: YouTubeVideo): WatchAction? {
    var choosing by remember(video.videoId) { mutableStateOf(false) }
    val watch = LocalWatchLater.current?.action(video)
    val editor = com.garulf.overwatch.home.band.LocalHomeEditor.current
    val pin = com.garulf.overwatch.youtube.parseChannelId(video.channelId.value)?.let { id ->
        editor?.shortcut("channel/${id.value}", video.channelTitle ?: id.value)
    }
    if (choosing && pin != null) {
        com.garulf.overwatch.settings.ui.SettingsOverlay({ choosing = false }) {
            com.garulf.overwatch.ui.modal.ChoiceModal(
                video.channelTitle ?: "YouTube", listOf(listOfNotNull(watch, pin).map { com.garulf.overwatch.ui.modal.ModalRow(it, it.label) }),
                onChoose = { it.run(); choosing = false }, onDismiss = { choosing = false },
            )
        }
    }
    return if (pin == null) watch else WatchAction("Options") { choosing = true }
}
