package com.garulf.overwatch.stream

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.games.ui.WakeDialog
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.MenuActionStyle
import com.garulf.overwatch.ui.modal.ModalRow
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

sealed interface StreamPhase {
    data class Connecting(val text: String) : StreamPhase

    data class Waking(val pcName: String) : StreamPhase

    data class AskQuit(val runningTitle: String) : StreamPhase

    data class Failed(val message: String, val offerCompatibility: Boolean = false) : StreamPhase

    data object Streaming : StreamPhase
}

enum class StreamMenuChoice { RESUME, STATS, DISCONNECT, QUIT }

private enum class Answer { YES, NO }

private enum class FailChoice { RETRY, COMPATIBILITY, BACK }

internal const val STREAM_BACKDROP_TAG = "stream-backdrop"

private val BackdropShade = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.3f),
    0.45f to Color.Black.copy(alpha = 0.45f),
    0.72f to Color.Black.copy(alpha = 0.8f),
    1f to Color.Black.copy(alpha = 0.9f),
)

@Composable
fun StreamScreen(
    phase: StreamPhase,
    title: String,
    art: ImageBitmap?,
    backdrops: List<Any>,
    imageLoader: ImageLoader,
    menuOpen: Boolean,
    stats: String?,
    poorConnection: Boolean,
    onAnswer: (Boolean) -> Unit,
    onRetry: (Boolean) -> Unit,
    onMenu: (StreamMenuChoice?) -> Unit,
    onLeave: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        if (phase == StreamPhase.Streaming) {
            Streaming(menuOpen, stats, poorConnection, onMenu)
        } else {
            Backdrop(art, backdrops, imageLoader)
            BeforeStream(phase, title, art, onAnswer, onRetry, onLeave)
        }
    }
}

@Composable
private fun BeforeStream(
    phase: StreamPhase,
    title: String,
    art: ImageBitmap?,
    onAnswer: (Boolean) -> Unit,
    onRetry: (Boolean) -> Unit,
    onLeave: () -> Unit,
) {
    when (phase) {
        is StreamPhase.Connecting -> Starting(title, art, phase.text, onLeave)
        is StreamPhase.Waking -> WakeDialog(phase.pcName, onCancel = onLeave)
        is StreamPhase.AskQuit -> ChoiceModal(
            title = "Quit ${phase.runningTitle} and start $title?",
            groups = listOf(
                listOf(
                    ModalRow(Answer.YES, "Quit and start", style = MenuActionStyle.PLAY),
                    ModalRow(Answer.NO, "Keep playing ${phase.runningTitle}"),
                ),
            ),
            onChoose = { onAnswer(it == Answer.YES) },
            onDismiss = { onAnswer(false) },
        )
        is StreamPhase.Failed -> ChoiceModal(
            title = phase.message,
            groups = listOf(buildList<ModalRow<FailChoice>> {
                if (phase.offerCompatibility) {
                    add(ModalRow(FailChoice.COMPATIBILITY, "Resume in compatibility mode", tag = "H.264 SDR for this session"))
                }
                add(ModalRow(FailChoice.RETRY, "Try again"))
                add(ModalRow(FailChoice.BACK, "Back"))
            }),
            onChoose = { if (it == FailChoice.BACK) onLeave() else onRetry(it == FailChoice.COMPATIBILITY) },
            onDismiss = onLeave,
        )
        StreamPhase.Streaming -> Unit
    }
}

/** The first of [backdrops] that loads, sharp and full screen. Until then, or without one, the box art blurred. */
@Composable
private fun Backdrop(art: ImageBitmap?, backdrops: List<Any>, imageLoader: ImageLoader) {
    var candidates by remember(backdrops) { mutableStateOf(backdrops) }
    var loaded by remember(backdrops) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) {
        if (art != null && !loaded) {
            Image(
                art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(40.dp).alpha(0.35f),
            )
        }
        candidates.firstOrNull()?.let { picture ->
            AsyncImage(
                model = picture,
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                onError = { candidates = candidates.drop(1) },
                modifier = Modifier.fillMaxSize().testTag(STREAM_BACKDROP_TAG),
            )
        }
        if (loaded) Box(Modifier.fillMaxSize().background(BackdropShade))
    }
}

@Composable
private fun Starting(title: String, art: ImageBitmap?, text: String, onLeave: () -> Unit) {
    BackHandler(onBack = onLeave)
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        if (art != null) {
            Image(
                art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.width(200.dp).height(300.dp).clip(RoundedCornerShape(6.dp)),
            )
        }
        Text(title, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(text, color = LocalAccent.current, fontSize = 18.sp)
    }
}

@Composable
private fun BoxScope.Streaming(menuOpen: Boolean, stats: String?, poorConnection: Boolean, onMenu: (StreamMenuChoice?) -> Unit) {
    if (stats != null) {
        Text(
            stats,
            color = Color.White,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(24.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp)).padding(10.dp),
        )
    }
    if (poorConnection) PoorConnectionSpinner(Modifier.align(Alignment.TopEnd).padding(24.dp))
    if (menuOpen) {
        ChoiceModal(
            title = "Streaming",
            groups = listOf(
                listOf(ModalRow(StreamMenuChoice.RESUME, "Resume", style = MenuActionStyle.PLAY)),
                listOf(
                    ModalRow(StreamMenuChoice.STATS, if (stats == null) "Show stats" else "Hide stats"),
                    ModalRow(StreamMenuChoice.DISCONNECT, "Disconnect", tag = "Game keeps running on your PC"),
                    ModalRow(StreamMenuChoice.QUIT, "Quit game", style = MenuActionStyle.STOP),
                ),
            ),
            onChoose = onMenu,
            onDismiss = { onMenu(null) },
        )
    }
}

@Composable
private fun PoorConnectionSpinner(modifier: Modifier = Modifier) {
    val angle by rememberInfiniteTransition(label = "poor connection").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "poor connection rotation",
    )
    Canvas(
        modifier
            .size(36.dp)
            .background(Color.Black.copy(alpha = 0.6f), CircleShape)
            .padding(9.dp)
            .graphicsLayer { rotationZ = angle }
            .progressSemantics()
            .semantics { contentDescription = "Poor connection" },
    ) {
        drawArc(Color.White, -90f, 270f, false, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}
