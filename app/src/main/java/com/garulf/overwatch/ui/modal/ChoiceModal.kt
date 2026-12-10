package com.garulf.overwatch.ui.modal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.withFrameNanos
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

data class ModalRow<T>(val value: T, val label: String, val tag: String? = null, val checked: Boolean = false)

internal val RowFocusFill = Color(0xFFE4EAEF)
internal val RowFocusText = Color(0xFF101820)

const val CHOICE_MODAL_TAG = "choice-modal"

private val ScrimColor = Color.Black.copy(alpha = 0.75f)
private val RowFill = Color(0xFF23262E)
private val GroupLine = Color(0xFF0E1014)
private val ModalWidth = 208.dp
private val RowHeight = 34.dp
private val GroupGap = 2.dp
private val TitleGap = 10.dp
private const val CANCEL_LABEL = "Cancel"
private const val TITLE_MAX_LINES = 2
private const val MIN_CHECK_CONTRAST = 3f
private const val DARKEN_STEPS = 20
private const val CHECKMARK = "\u2713"

private sealed interface Choice<out T> {
    data class Value<T>(val value: T) : Choice<T>
    data object Dismiss : Choice<Nothing>
}

@Composable
fun <T> ChoiceModal(
    title: String,
    groups: List<List<ModalRow<T>>>,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var settled by remember { mutableStateOf(false) }
    val settle: (Choice<T>) -> Unit = { choice ->
        if (!settled) {
            settled = true
            when (choice) {
                is Choice.Value -> onChoose(choice.value)
                Choice.Dismiss -> onDismiss()
            }
        }
    }
    BackHandler { settle(Choice.Dismiss) }

    val shown = groups.filter { it.isNotEmpty() }.map { group -> group.map { Choice.Value(it.value) to it } }
    val cancelGroup = listOf<Pair<Choice<T>, ModalRow<T>?>>(Choice.Dismiss to null)
    val all: List<List<Pair<Choice<T>, ModalRow<T>?>>> = shown + listOf(cancelGroup)
    val rows = all.flatten()
    val reserveCheckColumn = rows.any { it.second?.checked == true }
    val initialIndex = rows.indexOfFirst { it.second?.checked == true }.coerceAtLeast(0)
    val choices = rows.map { it.first }
    val initialChoice = choices[initialIndex]
    val requesters = remember { mutableMapOf<Choice<T>, FocusRequester>() }
    val focusedChoice = remember { arrayOfNulls<Choice<T>>(1) }
    LaunchedEffect(choices) {
        if (focusedChoice[0] in choices) return@LaunchedEffect
        withFrameNanos {}
        requesters.getOrPut(initialChoice) { FocusRequester() }.requestFocusIfAttached()
    }

    Box(
        modifier
            .fillMaxSize()
            .background(ScrimColor)
            .onPreviewKeyEvent { it.key == Key.Menu || it.key == Key.Search }
            .focusProperties { canFocus = false }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(ModalWidth)
                .testTag(CHOICE_MODAL_TAG)
                .focusProperties { onExit = { if (!settled) cancelFocusChange() } }
                .focusGroup(),
        ) {
            Text(
                title,
                color = Color.White,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                maxLines = TITLE_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(bottom = TitleGap),
            )
            all.forEachIndexed { groupIndex, group ->
                if (groupIndex > 0) Spacer(Modifier.fillMaxWidth().height(GroupGap).background(GroupLine))
                group.forEach { (choice, row) ->
                    key(choice) {
                        ChoiceRow(
                            label = row?.label ?: CANCEL_LABEL,
                            tag = row?.tag,
                            checked = row?.checked == true,
                            reserveCheckColumn = reserveCheckColumn && row != null,
                            onClick = { settle(choice) },
                            onFocused = { focusedChoice[0] = choice },
                            modifier = Modifier.focusRequester(requesters.getOrPut(choice) { FocusRequester() }),
                        )
                    }
                }
            }
        }
    }
}

internal fun checkmarkColor(accent: Color, focused: Boolean): Color {
    if (!focused) return accent
    return (0..DARKEN_STEPS).asSequence()
        .map { step -> lerp(accent, RowFocusText, step.toFloat() / DARKEN_STEPS) }
        .first { contrast(it, RowFocusFill) >= MIN_CHECK_CONTRAST }
}

private fun contrast(a: Color, b: Color): Float {
    val lighter = maxOf(a.luminance(), b.luminance())
    val darker = minOf(a.luminance(), b.luminance())
    return (lighter + 0.05f) / (darker + 0.05f)
}

@Composable
private fun ChoiceRow(
    label: String,
    tag: String?,
    checked: Boolean,
    reserveCheckColumn: Boolean,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val textColor = if (focused) RowFocusText else Color.White
    Row(
        modifier
            .fillMaxWidth()
            .height(RowHeight)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .background(if (focused) RowFocusFill else RowFill)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (reserveCheckColumn) {
            Text(
                if (checked) CHECKMARK else "",
                color = checkmarkColor(LocalAccent.current, focused),
                fontSize = 11.sp,
                modifier = Modifier.width(12.dp),
            )
        }
        Text(label, color = textColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (tag != null) {
            Text(
                tag,
                color = if (focused) RowFocusText else OverwatchColors.Muted,
                fontSize = 9.sp,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
