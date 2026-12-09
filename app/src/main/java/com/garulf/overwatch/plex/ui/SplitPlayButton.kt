package com.garulf.overwatch.plex.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.zIndex
import com.garulf.overwatch.ui.focusOutline
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayButtonModel
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlayRow
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

private val PlayGreen = OverwatchColors.Green
private val ResumeBlue = OverwatchColors.Accent
private val MenuFill = Color(0xFF1F252C)
private val MenuBorder = OverwatchColors.Segment
private val MenuDivider = OverwatchColors.Segment
private val RowFocusFill = Color(0xFFE4EAEF)
private val RowFocusText = Color(0xFF101820)

val SPLIT_BUTTON_HEIGHT = 45.dp
val SPLIT_MAIN_WIDTH = 200.dp
private val SEGMENT_CORNER = 2.dp
private val DROPDOWN_GAP = 4.dp

fun primaryButtonColor(resuming: Boolean): Color = if (resuming) ResumeBlue else PlayGreen

/** Lays the child out at its own size, anywhere, while taking no room in its parent. */
private fun Modifier.outOfFlow(): Modifier = layout { measurable, _ ->
    val placeable = measurable.measure(Constraints())
    layout(0, 0) { placeable.place(0, 0) }
}

const val SPLIT_MAIN_TAG = "split-main"
const val SPLIT_CHEVRON_TAG = "split-chevron"

@Composable
fun SplitPlayButton(
    model: PlayButtonModel,
    onPlay: () -> Unit,
    onPick: (PlayOption) -> Unit,
    onAction: (PlayAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val chevronFocus = remember { FocusRequester() }
    val close = {
        open = false
        chevronFocus.requestFocusIfAttached()
        Unit
    }
    BackHandler(enabled = open) { close() }

    Box(modifier) {
        Row(Modifier.height(SPLIT_BUTTON_HEIGHT).focusGroup()) {
            MainSegment(model.label, primaryButtonColor(model.resuming), onPlay)
            ChevronSegment(chevronFocus) { open = true }
        }
        if (open) {
            DropdownMenu(
                model = model,
                onPick = { close(); onPick(it) },
                onAction = { close(); onAction(it) },
                modifier = Modifier.offset(x = SPLIT_MAIN_WIDTH, y = SPLIT_BUTTON_HEIGHT + DROPDOWN_GAP).outOfFlow(),
            )
        }
    }
}

@Composable
private fun MainSegment(label: String, color: Color, onPlay: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(topStart = SEGMENT_CORNER, bottomStart = SEGMENT_CORNER)
    Row(
        Modifier
            .width(SPLIT_MAIN_WIDTH)
            .fillMaxHeight()
            .zIndex(if (focused) 1f else 0f)
            .onFocusChanged { focused = it.isFocused }
            .focusOutline(focused)
            .background(color, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onPlay)
            .padding(start = 18.dp)
            .testTag(SPLIT_MAIN_TAG),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayGlyph(Modifier.size(width = 16.dp, height = 18.dp))
        Text(label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(start = 18.dp))
    }
}

@Composable
private fun PlayGlyph(modifier: Modifier) {
    Canvas(modifier) {
        val triangle = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, size.height / 2f)
            lineTo(0f, size.height)
            close()
        }
        drawPath(triangle, Color.White)
    }
}

@Composable
private fun ChevronSegment(focusRequester: FocusRequester, onOpen: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(topEnd = SEGMENT_CORNER, bottomEnd = SEGMENT_CORNER)
    Box(
        Modifier
            .width(SPLIT_BUTTON_HEIGHT)
            .fillMaxHeight()
            .zIndex(if (focused) 1f else 0f)
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .focusOutline(focused)
            .background(OverwatchColors.Segment, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
            .testTag(SPLIT_CHEVRON_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 16.dp, height = 10.dp)) {
            val stroke = 2.5.dp.toPx()
            val chevron = Path().apply {
                moveTo(stroke / 2f, stroke / 2f)
                lineTo(size.width / 2f, size.height - stroke / 2f)
                lineTo(size.width - stroke / 2f, stroke / 2f)
            }
            drawPath(chevron, Color.White, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DropdownMenu(
    model: PlayButtonModel,
    onPick: (PlayOption) -> Unit,
    onAction: (PlayAction) -> Unit,
    modifier: Modifier,
) {
    val firstRow = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstRow.requestFocusIfAttached() }
    val firstIndex = model.rows.indexOfFirst { it !is PlayRow.Divider }
    Column(
        modifier
            .width(345.dp)
            .background(MenuFill)
            .border(1.dp, MenuBorder)
            .padding(vertical = 4.dp)
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup(),
    ) {
        model.rows.forEachIndexed { index, row ->
            val rowModifier = if (index == firstIndex) Modifier.focusRequester(firstRow) else Modifier
            when (row) {
                PlayRow.Divider -> Box(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(1.dp).background(MenuDivider))
                is PlayRow.Pick -> MenuRow(
                    label = row.label,
                    tag = row.tag,
                    checked = row.option == model.default,
                    onClick = { onPick(row.option) },
                    modifier = rowModifier,
                )
                is PlayRow.Action -> MenuRow(row.label, row.tag, checked = false, onClick = { onAction(row.action) }, modifier = rowModifier)
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, tag: String?, checked: Boolean, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val textColor = if (focused) RowFocusText else OverwatchColors.Soft
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 19.dp)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) RowFocusFill else Color.Transparent)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(if (checked) "✓" else "", color = textColor, fontSize = 11.sp, modifier = Modifier.width(12.dp))
        Text(label, color = textColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (tag != null) {
            Text(tag, color = if (focused) RowFocusText else OverwatchColors.Muted, fontSize = 9.sp, maxLines = 1, modifier = Modifier.wrapContentWidth())
        }
    }
}
