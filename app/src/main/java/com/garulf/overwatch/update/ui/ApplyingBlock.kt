package com.garulf.overwatch.update.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.theme.LocalInk
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.onPage
import com.garulf.overwatch.update.UpdateState
import java.util.Locale

private val BlockWidth = 150.dp
private val BarHeight = 6.dp
private val BarShape = RoundedCornerShape(50)
private val BytesGap = 3.75.dp
private const val FILL_MS = 300
private const val SWEEP_MS = 1_000
private const val SWEEP_WIDTH = 0.4f
private const val SWEEP_FROM = -0.4f
private const val SWEEP_TO = 2f
private const val BYTES_PER_MB = 1_000_000.0
private const val MIN_ETA_SAMPLE_MS = 2_000L
private const val MAX_ETA_MS = 48 * 60 * 60 * 1_000L
private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3_600L

internal const val APPLYING_BAR_TAG = "applying-bar"
internal const val APPLYING_SWEEP_TAG = "applying-sweep"

private data class Sample(val bytes: Long, val at: Long)

/** Steam's Applying block: ETA and "Applying N%" over a 6 dp bar, then the byte counts. */
@Composable
internal fun ApplyingBlock(state: UpdateState, rowFocused: Boolean, clock: () -> Long) {
    val downloading = state as? UpdateState.Downloading
    val percent = downloading?.let { percentOf(it.bytes, it.total) } ?: 0
    val fraction = downloading?.let { if (it.total > 0) it.bytes.toFloat() / it.total else 0f }
    val eta = downloading?.let { rememberEta(it, clock) }
    Column(Modifier.width(BlockWidth)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BlockText(eta.orEmpty(), LocalInk.current.text)
            BlockText(if (percent > 0) "Applying $percent%" else "Applying", OverwatchColors.Accent.onPage())
        }
        ProgressBar(fraction, rowFocused)
        if (downloading != null && downloading.total > 0) BytesLine(downloading.bytes, downloading.total)
    }
}

@Composable
private fun BlockText(text: String, color: Color) {
    Text(text, color = color, fontSize = 9.sp, lineHeight = 16.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
}

@Composable
private fun ProgressBar(fraction: Float?, rowFocused: Boolean) {
    val track = if (rowFocused) LocalInk.current.focusedTrack else LocalInk.current.line
    Box(Modifier.fillMaxWidth().height(BarHeight).clip(BarShape).background(track).testTag(APPLYING_BAR_TAG)) {
        if (fraction == null) {
            Sweep()
        } else {
            val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(FILL_MS), label = "applyingFill")
            Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(OverwatchColors.Accent.onPage(), BarShape))
        }
    }
}

@Composable
private fun Sweep() {
    val offset by rememberInfiniteTransition(label = "applyingSweep").animateFloat(
        initialValue = SWEEP_FROM,
        targetValue = SWEEP_TO,
        animationSpec = infiniteRepeatable(tween(SWEEP_MS, easing = LinearEasing)),
        label = "applyingSweepOffset",
    )
    val color = OverwatchColors.Accent.onPage()
    Box(
        Modifier.fillMaxSize().testTag(APPLYING_SWEEP_TAG).drawBehind {
            val segment = size.width * SWEEP_WIDTH
            val left = size.width * (offset + (1f - SWEEP_WIDTH) / 2f)
            drawRoundRect(
                color,
                topLeft = Offset(left, 0f),
                size = Size(segment, size.height),
                cornerRadius = CornerRadius(size.height / 2f),
            )
        },
    )
}

@Composable
private fun BytesLine(bytes: Long, total: Long) {
    val ink = LocalInk.current
    val line = buildAnnotatedString {
        withStyle(SpanStyle(color = ink.text)) { append(megabytes(bytes)) }
        withStyle(SpanStyle(color = ink.icon)) { append(" / ") }
        withStyle(SpanStyle(color = ink.label)) { append(megabytes(total)) }
    }
    Text(line, fontSize = 9.sp, lineHeight = 16.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = BytesGap))
}

/** Average speed since this page first saw the download; null until there is enough to go on. */
@Composable
private fun rememberEta(state: UpdateState.Downloading, clock: () -> Long): String? {
    val start = remember(state.release.version) { Sample(state.bytes, clock()) }
    val elapsed = clock() - start.at
    val received = state.bytes - start.bytes
    if (elapsed < MIN_ETA_SAMPLE_MS || received <= 0 || state.total <= state.bytes) return null
    val remainingMs = (state.total - state.bytes) * elapsed / received
    return if (remainingMs > MAX_ETA_MS) null else timeLeft(remainingMs)
}

internal fun timeLeft(ms: Long): String {
    val seconds = (ms + 999) / 1_000
    return when {
        seconds < SECONDS_PER_MINUTE -> "$seconds sec left"
        seconds < SECONDS_PER_HOUR -> "${seconds / SECONDS_PER_MINUTE} min left"
        else -> "${seconds / SECONDS_PER_HOUR} hr ${seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE} min left"
    }
}

internal fun megabytes(bytes: Long): String = String.format(Locale.ROOT, "%.1f MB", bytes / BYTES_PER_MB)

private fun percentOf(bytes: Long, total: Long): Int =
    if (total <= 0) 0 else (bytes * 100 / total).toInt().coerceIn(0, 100)
