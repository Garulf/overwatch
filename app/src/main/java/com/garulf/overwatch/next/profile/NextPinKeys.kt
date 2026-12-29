package com.garulf.overwatch.next.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.ui.theme.LocalAccent

internal val NEXT_KEY = DpSize(76.dp, 42.dp)
private const val KEY_ALPHA = 0.08f

/** A digit, or Delete when [digit] is null. */
@Composable
internal fun NextPinKey(digit: Int?, onClick: () -> Unit, modifier: Modifier) {
    val tokens = LocalNextTokens.current
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) tokens.room else tokens.screen
    Box(
        modifier
            .size(NEXT_KEY)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) LocalAccent.current else tokens.screen.copy(alpha = KEY_ALPHA), CircleShape)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (digit == null) NextIcon(NextGlyph.BACKSPACE, ink, size = 18.dp, description = "Delete")
        else BasicText("$digit", style = NextType.row.copy(color = ink))
    }
}

@Composable
internal fun NextPinDot(filled: Boolean) {
    val accent = LocalAccent.current
    Box(
        Modifier
            .size(12.dp)
            .background(if (filled) accent else Color.Transparent, CircleShape)
            .border(1.5.dp, if (filled) accent else LocalNextTokens.current.dim, CircleShape),
    )
}
