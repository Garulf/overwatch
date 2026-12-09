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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.home.focusRing
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayButtonModel
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlayRow
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

private val MainTop = Color(0xFF59BF40)
private val MainBottom = Color(0xFF3E9B2C)
private val ChevronFill = Color(0xFF3A9A29)
private val ChevronBorder = Color(0xFF2A7A1D)
private val MenuFill = Color(0xFF1A2733)
private val MenuBorder = Color(0xFF3A4E60)
private val MenuDivider = Color(0xFF33465A)
private val RowFocusFill = Color(0xFFE4EAEF)
private val RowFocusText = Color(0xFF101820)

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
        Row(Modifier.height(33.dp).focusGroup()) {
            MainSegment(model.label, onPlay)
            ChevronSegment(chevronFocus) { open = true }
        }
        if (open) {
            DropdownMenu(
                model = model,
                onPick = { close(); onPick(it) },
                onAction = { close(); onAction(it) },
                modifier = Modifier.offset(y = 37.dp).outOfFlow(),
            )
        }
    }
}

@Composable
private fun MainSegment(label: String, onPlay: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 2.dp, bottomStart = 2.dp)
    Box(
        Modifier
            .fillMaxHeight()
            .onFocusChanged { focused = it.isFocused }
            .focusRing(focused, shape)
            .background(Brush.verticalGradient(listOf(MainTop, MainBottom)), shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onPlay)
            .padding(horizontal = 24.dp)
            .testTag(SPLIT_MAIN_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp)
    }
}

@Composable
private fun ChevronSegment(focusRequester: FocusRequester, onOpen: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp)
    Box(
        Modifier
            .width(31.dp)
            .fillMaxHeight()
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .focusRing(focused, shape)
            .background(ChevronFill, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
            .testTag(SPLIT_CHEVRON_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.align(Alignment.CenterStart).width(1.dp).fillMaxHeight().background(ChevronBorder))
        Text("▾", color = Color.White, fontSize = 13.sp)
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
