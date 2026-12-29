package com.garulf.overwatch.profile.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.next.profile.NEXT_KEY
import com.garulf.overwatch.next.profile.NextPinDot
import com.garulf.overwatch.next.profile.NextPinKey
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.modal.RegisterModal
import com.garulf.overwatch.ui.theme.LocalInk
import com.garulf.overwatch.ui.theme.onPage

const val PIN_LENGTH = 4
private val dotSize = 7.dp
private val keyShape = RoundedCornerShape(3.dp)
private val keyWidth = 40.dp
private val keyHeight = 32.dp
private val messageColor = Color(0xFFFFC82C)
private val messageSlot = 21.dp
private val nextMessageSlot = 34.dp
private val warningSize = 18.dp

private val digitKeys = mapOf(
    Key.Zero to 0, Key.One to 1, Key.Two to 2, Key.Three to 3, Key.Four to 4,
    Key.Five to 5, Key.Six to 6, Key.Seven to 7, Key.Eight to 8, Key.Nine to 9,
)

private sealed interface PadKey {
    data class Digit(val value: Int) : PadKey
    data object Delete : PadKey
    data object Blank : PadKey
}

private val padRows = listOf(
    listOf(PadKey.Digit(1), PadKey.Digit(2), PadKey.Digit(3)),
    listOf(PadKey.Digit(4), PadKey.Digit(5), PadKey.Digit(6)),
    listOf(PadKey.Digit(7), PadKey.Digit(8), PadKey.Digit(9)),
    listOf(PadKey.Delete, PadKey.Digit(0), PadKey.Blank),
)

@Composable
fun PinPad(
    title: String,
    filled: Int,
    message: String?,
    enabled: Boolean,
    onDigit: (Int) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val firstKey = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstKey.requestFocusIfAttached() }
    RegisterModal()
    Column(
        modifier = modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val digit = digitKeys[event.key]
            when {
                digit != null -> true.also { if (enabled) onDigit(digit) }
                event.key == Key.Backspace -> true.also { if (enabled) onDelete() }
                else -> false
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val next = interfaceStyle() == InterfaceStyle.NEXT
        if (next) BasicText(title, style = NextType.item.copy(color = LocalInk.current.text))
        else Text(title, color = LocalInk.current.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(if (next) 12.dp else 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(if (next) 14.dp else 8.dp)) {
            repeat(PIN_LENGTH) { index -> if (next) NextPinDot(filled > index) else Dot(filled > index) }
        }
        Box(Modifier.heightIn(min = if (next) nextMessageSlot else messageSlot), contentAlignment = Alignment.Center) {
            if (message != null) PinMessage(message)
        }
        Spacer(Modifier.height(4.dp))
        val gap = if (next) 8.dp else 5.dp
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            padRows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { padKey ->
                        when (padKey) {
                            is PadKey.Digit -> PadButton(
                                digit = padKey.value,
                                modifier = if (padKey.value == 1) Modifier.focusRequester(firstKey) else Modifier,
                            ) { if (enabled) onDigit(padKey.value) }
                            PadKey.Delete -> PadButton(null, Modifier) { if (enabled) onDelete() }
                            PadKey.Blank -> Spacer(Modifier.size(if (next) NEXT_KEY else DpSize(keyWidth, keyHeight)))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Dot(filled: Boolean) {
    val shape = CircleShape
    val ink = LocalInk.current.text
    Box(
        Modifier
            .size(dotSize)
            .border(1.dp, ink, shape)
            .background(if (filled) ink else Color.Transparent, shape),
    )
}

/** A digit, or Delete when [digit] is null. */
@Composable
private fun PadButton(digit: Int?, modifier: Modifier, onClick: () -> Unit) {
    val tagged = modifier.testTag("pin:${digit ?: "delete"}")
    if (interfaceStyle() == InterfaceStyle.NEXT) NextPinKey(digit, onClick, tagged)
    else BigPictureKey(digit?.toString() ?: "Delete", onClick, tagged)
}

@Composable
private fun BigPictureKey(label: String, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val ink = LocalInk.current
    Box(
        modifier = modifier
            .size(keyWidth, keyHeight)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) ink.text else ink.text.copy(alpha = 0.09f), keyShape)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (focused) ink.page else ink.text, fontSize = if (label.length > 1) 9.sp else 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PinMessage(message: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Image(warningIcon, contentDescription = null, modifier = Modifier.size(warningSize))
        Text(message, color = messageColor.onPage(), fontSize = 13.5.sp, modifier = Modifier.weight(1f, fill = false))
    }
}

private val warningIcon: ImageVector = ImageVector.Builder(
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).apply {
    fill("M12 2.5L22.5 21h-21z", messageColor)
    fill("M10.9 9h2.2l-.4 6.5h-1.4zM12 16.7a1.3 1.3 0 1 1 0 2.6a1.3 1.3 0 0 1 0-2.6z", Color.Black)
}.build()
