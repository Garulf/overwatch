package com.garulf.overwatch.next.player

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.CardRow
import com.garulf.overwatch.next.ui.FactsRow
import com.garulf.overwatch.next.ui.NextRows
import com.garulf.overwatch.next.ui.NextRowsFocus
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.PlotText
import com.garulf.overwatch.next.ui.height
import com.garulf.overwatch.next.ui.rememberNextRowsFocus
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.ratingsText
import com.garulf.overwatch.plex.ui.formatReleaseDate
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.requestFocusIfAttached

internal const val INFO_SHEET_TAG = "info-sheet"

private const val FOCUS_ATTEMPTS = 20
private const val MIN_PLOT_LINES = 3
private val PLOT_LINE = 17.dp
private val AROUND_PLOT = 130.dp
private val TEXT_WIDTH = 620.dp
private val FOOT = 12.dp
private val FOOT_WITHOUT_ROWS = 48.dp
private val HEADER_GAP = 18.dp
private val RISE = 120.dp

internal class SheetText(val title: String, val facts: List<String>, val genres: List<String>, val plot: String?)

/** Date, age rating and scores, as far as they are known. */
internal fun PlexRichDetail.sheetFacts(movie: Boolean): List<String> = listOfNotNull(
    formatReleaseDate(releaseDate)?.let { if (movie) "Released $it" else "Aired $it" },
    contentRating?.let { "Rated $it" },
    ratingsText(ratings),
)

/** Opens what is under a player's buttons. Holding Down on the way there doesn't run into it. */
internal fun Modifier.downOpens(open: () -> Unit): Modifier = onPreviewKeyEvent { event ->
    val key = event.nativeKeyEvent
    if (key.keyCode != KeyEvent.KEYCODE_DPAD_DOWN) return@onPreviewKeyEvent false
    if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) open()
    true
}

/**
 * Leaves out the repeats of an Up or Down that was already held when this came on screen, so that one long press
 * doesn't run through a sheet and the controls above it.
 */
@Composable
internal fun Modifier.freshUpAndDown(): Modifier {
    val begun = remember { mutableSetOf<Int>() }
    return onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        if (key.keyCode != KeyEvent.KEYCODE_DPAD_UP && key.keyCode != KeyEvent.KEYCODE_DPAD_DOWN) return@onPreviewKeyEvent false
        if (key.repeatCount == 0) begun += key.keyCode
        key.keyCode !in begun
    }
}

/** Hints that there is more under the buttons. */
@Composable
internal fun MoreBelow(modifier: Modifier = Modifier) =
    NextIcon(NextGlyph.CARET_DOWN, LocalNextTokens.current.dim, modifier.padding(bottom = 11.dp), size = 14.dp)

/**
 * What there is to know about the playing title, over the foot of the picture. Up from the first of the [rows] or
 * Back closes it. Rows that arrive later go under the ones that are there.
 */
@Composable
internal fun <E : CardEntry> InfoSheet(
    text: SheetText,
    rows: List<CardRow<E>>,
    close: () -> Unit,
    focus: NextRowsFocus = rememberNextRowsFocus(),
    card: @Composable (entry: E, shape: NextShape, focused: Boolean, modifier: Modifier) -> Unit,
) {
    BackHandler(onBack = close)
    val lowEffects = LocalLowEffects.current
    val header = remember { FocusRequester() }
    val risen = remember { Animatable(if (lowEffects) 1f else 0f) }
    val current = focus.rowIndex(rows)
    LaunchedEffect(Unit) { risen.animateTo(1f, NextMotion.scroll(lowEffects)) }
    LaunchedEffect(rows.isEmpty()) {
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            val target = if (rows.isEmpty()) header else focus.destination(rows[focus.rowIndex(rows)])
            if (target?.requestFocusIfAttached() == true) return@LaunchedEffect
        }
    }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .testTag(INFO_SHEET_TAG)
            .freshUpAndDown()
            .onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                if (key.keyCode != KeyEvent.KEYCODE_DPAD_UP || focus.rowIndex(rows) > 0) return@onPreviewKeyEvent false
                if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) close()
                true
            }
            .graphicsLayer { alpha = risen.value }
            .sheetShade(),
    ) {
        val rising = Modifier.graphicsLayer { translationY = RISE.toPx() * (1f - risen.value) }
        val headerSpace = rows.firstOrNull()?.let { maxHeight - it.height - FOOT - HEADER_GAP } ?: (maxHeight - FOOT_WITHOUT_ROWS)
        val plotLines = ((headerSpace - AROUND_PLOT) / PLOT_LINE).toInt().coerceAtLeast(MIN_PLOT_LINES)
        val headerFoot by animateDpAsState(
            headerSpace,
            NextMotion.scroll(lowEffects),
            label = "sheetHeader",
        )
        val shown by animateFloatAsState(if (current == 0) 1f else 0f, NextMotion.focus(lowEffects), label = "sheetText")
        Box(
            rising.fillMaxWidth().height(headerFoot).graphicsLayer { alpha = shown }.padding(horizontal = SAFE_X),
            contentAlignment = Alignment.BottomStart,
        ) {
            val staying = Modifier.focusRequester(header).focusProperties {
                left = FocusRequester.Cancel
                right = FocusRequester.Cancel
                down = FocusRequester.Cancel
            }
            SheetHeader(text, plotLines, staying.focusable(enabled = rows.isEmpty()))
        }
        rows.getOrNull(current)?.let { row ->
            NextRows(rows, focus, restingY = null, up = { null }, rising, focusedY = maxHeight - row.height - FOOT, card = card)
        }
    }
}

@Composable
private fun SheetHeader(text: SheetText, plotLines: Int, modifier: Modifier) {
    val tokens = LocalNextTokens.current
    Column(modifier.width(TEXT_WIDTH)) {
        BasicText(text.title, style = NextType.title.copy(color = tokens.screen), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (text.facts.isNotEmpty()) FactsRow(text.facts, Modifier.padding(top = 10.dp))
        text.plot?.takeIf { it.isNotBlank() }?.let {
            PlotText(it, plotLines, fadeFrom = 0.7f, modifier = Modifier.padding(top = 10.dp))
        }
        if (text.genres.isNotEmpty()) {
            BasicText(
                text.genres.joinToString(" / "),
                style = NextType.meta.copy(color = tokens.dim),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private fun Modifier.sheetShade(): Modifier = drawBehind {
    drawRect(
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.1f),
            0.3f to Color.Black.copy(alpha = 0.6f),
            0.6f to Color.Black.copy(alpha = 0.86f),
            1f to Color.Black.copy(alpha = 0.94f),
        ),
    )
}
