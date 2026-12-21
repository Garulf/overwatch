package com.garulf.overwatch.ui.split

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.pageMenuEdge
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.theme.OverwatchColors

val SPLIT_BUTTON_HEIGHT = 36.dp
val SPLIT_MAIN_MIN_WIDTH = 158.dp
val SPLIT_CORNER = 1.5.dp
private val SPLIT_CHEVRON_WIDTH = 18.dp
private val CONTENT_PADDING = 12.dp
private val ICON_BOX = 18.dp
private val PLAY_TRIANGLE_HEIGHT = 13.5.dp
private val CHEVRON_ICON = 9.dp
private val STOP_GLYPH = 13.5.dp
private val STOP_STROKE = 2.25.dp
private const val TRIANGLE_ASPECT = 0.866f

val SplitContainer = Color(0x2BDCDEDF)
val SplitDisabledFocused = Color(0xFF3D4450)
private val GreenShine = Color(0xFFBDE5B3)
private val BlueShine = Color(0xFFB3DFFF)
private const val DISABLED_LABEL_ALPHA = 0.5f
private val StopFill = Color(0x24ACB2C9)
private val StopGlyphIdle = Color.White.copy(alpha = 0.5f)

fun toneColor(tone: SplitTone): Color = when (tone) {
    SplitTone.PLAY -> OverwatchColors.Green
    SplitTone.RESUME, SplitTone.NEUTRAL -> OverwatchColors.Accent
}

fun shineColor(tone: SplitTone): Color = if (tone == SplitTone.PLAY) GreenShine else BlueShine

/** The main segment's fill: the tone while focused, a dark grey when it cannot play (lighter while focused). */
fun mainSegmentFill(tone: SplitTone, enabled: Boolean, focused: Boolean): Color = when {
    !enabled -> if (focused) SplitDisabledFocused else OverwatchColors.MenuRaised
    focused -> toneColor(tone)
    else -> Color.Transparent
}

fun mainSegmentContent(enabled: Boolean, focused: Boolean): Color =
    if (enabled || focused) Color.White else Color.White.copy(alpha = DISABLED_LABEL_ALPHA)

const val SPLIT_MAIN_TAG = "split-main"
const val SPLIT_CHEVRON_TAG = "split-chevron"
const val SPLIT_STOP_TAG = "split-stop"

@Composable
fun <P, A> SplitButton(
    ui: SplitButtonUi<P, A>,
    onPlay: () -> Unit,
    modals: SplitModalState,
    modifier: Modifier = Modifier,
    onStop: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    var stopFocused by remember { mutableStateOf(false) }
    LaunchedEffect(ui.stoppable) {
        if (!ui.stoppable && stopFocused) modals.mainFocus.requestFocusIfAttached()
    }
    Row(modifier.height(SPLIT_BUTTON_HEIGHT).background(SplitContainer, RoundedCornerShape(SPLIT_CORNER)).focusGroup()) {
        val hasChoices = ui.hasChoices()
        MainSegment(ui, modals.mainFocus, squareEnd = hasChoices || ui.stoppable, if (ui.enabled) onPlay else ({}), onLongClick = onLongClick)
        if (ui.stoppable) StopSegment(onFocused = { stopFocused = it }, onStop = onStop)
        if (hasChoices) ChevronSegment(modals.chevronFocus) { modals.open(SplitModal.CHOICES) }
    }
}

@Composable
private fun MainSegment(ui: SplitButtonUi<*, *>, focusRequester: FocusRequester, squareEnd: Boolean, onPlay: () -> Unit, onLongClick: (() -> Unit)?) {
    var focused by remember { mutableStateOf(false) }
    val shape = if (squareEnd) {
        RoundedCornerShape(topStart = SPLIT_CORNER, bottomStart = SPLIT_CORNER)
    } else {
        RoundedCornerShape(SPLIT_CORNER)
    }
    val content = mainSegmentContent(ui.enabled, focused)
    val ok = if (ui.enabled) FooterHint.ok(ui.label) else FooterHint.hidden(FooterButton.Ok)
    val hints = if (onLongClick == null) Modifier.footerHints(ok) else Modifier.footerHints(ok, FooterHint(FooterButton.HoldOk, "Options"))
    Row(
        Modifier
            .widthIn(min = SPLIT_MAIN_MIN_WIDTH)
            .fillMaxHeight()
            .focusRequester(focusRequester)
            .pageMenuEdge()
            .then(hints)
            .onFocusChanged { focused = it.isFocused }
            .background(mainSegmentFill(ui.tone, ui.enabled, focused), shape)
            .focusShine(focused, shineColor(ui.tone), skip = LocalLowEffects.current || !ui.enabled)
            .combinedClickable(interactionSource = null, indication = null, onClick = onPlay, onLongClick = onLongClick)
            .padding(horizontal = CONTENT_PADDING)
            .testTag(SPLIT_MAIN_TAG),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(ICON_BOX), contentAlignment = Alignment.Center) {
            PlayGlyph(content, Modifier.size(width = PLAY_TRIANGLE_HEIGHT * TRIANGLE_ASPECT, height = PLAY_TRIANGLE_HEIGHT))
        }
        Text(
            ui.label,
            color = content,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(start = CONTENT_PADDING),
        )
    }
}

@Composable
private fun PlayGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val triangle = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, size.height / 2f)
            lineTo(0f, size.height)
            close()
        }
        drawPath(triangle, color)
    }
}

/** Steam's stop (X) beside Resume: a grey square that turns white with a black X when focused. */
@Composable
private fun StopSegment(onFocused: (Boolean) -> Unit, onStop: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier
            .size(SPLIT_BUTTON_HEIGHT)
            .footerHints(FooterHint.ok("Stop"))
            .onFocusChanged {
                focused = it.isFocused
                onFocused(it.isFocused)
            }
            .background(if (focused) Color.White else StopFill, RoundedCornerShape(SPLIT_CORNER))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onStop)
            .testTag(SPLIT_STOP_TAG),
        contentAlignment = Alignment.Center,
    ) {
        StopGlyph(if (focused) Color.Black else StopGlyphIdle, Modifier.size(STOP_GLYPH))
    }
}

@Composable
private fun StopGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val stroke = STOP_STROKE.toPx()
        drawLine(color, Offset(0f, 0f), Offset(size.width, size.height), stroke)
        drawLine(color, Offset(size.width, 0f), Offset(0f, size.height), stroke)
    }
}

@Composable
private fun ChevronSegment(focusRequester: FocusRequester, onOpen: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(topEnd = SPLIT_CORNER, bottomEnd = SPLIT_CORNER)
    Box(
        Modifier
            .width(SPLIT_CHEVRON_WIDTH)
            .fillMaxHeight()
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) Color.White else Color.Transparent, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
            .testTag(SPLIT_CHEVRON_TAG),
        contentAlignment = Alignment.Center,
    ) {
        ChevronGlyph(if (focused) OverwatchColors.Deep else OverwatchColors.MenuLabel, Modifier.size(CHEVRON_ICON))
    }
}

@Composable
internal fun ChevronGlyph(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val stroke = 1.5.dp.toPx()
        val top = size.height * 0.3f
        val chevron = Path().apply {
            moveTo(stroke / 2f, top)
            lineTo(size.width / 2f, size.height - top)
            lineTo(size.width - stroke / 2f, top)
        }
        drawPath(chevron, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
