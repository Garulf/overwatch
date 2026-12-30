package com.garulf.overwatch.next.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.LocalAccent

/** [lit] keeps the focused look, for a pill whose menu or panel is open. */
@Composable
internal fun NextPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    lit: Boolean = false,
    background: Color = LocalNextTokens.current.seat,
) {
    val tokens = LocalNextTokens.current
    var focused by remember { mutableStateOf(false) }
    val motion = NextMotion.focus<Color>(LocalLowEffects.current)
    val fill by animateColorAsState(if (focused || lit) LocalAccent.current else background, motion, label = "pillFill")
    val ink by animateColorAsState(if (focused || lit) tokens.room else tokens.screen, motion, label = "pillInk")
    Box(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .background(fill, CircleShape)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .height(36.dp)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = NextType.action.copy(color = ink), maxLines = 1)
    }
}
