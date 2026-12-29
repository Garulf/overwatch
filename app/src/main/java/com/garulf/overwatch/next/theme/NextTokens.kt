package com.garulf.overwatch.next.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class NextTokens(
    val room: Color,
    val seat: Color,
    val screen: Color,
    val dim: Color,
    val line: Color,
    val glowOpacity: Float,
    val fanartOpacity: Float,
    val light: Boolean,
)

val NextDark = NextTokens(
    room = Color(0xFF14151B),
    seat = Color(0xFF1E2029),
    screen = Color(0xFFF2F3F6),
    dim = Color(0xFF9A9DAB),
    line = Color(0xFF2C2F3A),
    glowOpacity = 1f,
    fanartOpacity = 0.30f,
    light = false,
)

val LocalNextTokens = staticCompositionLocalOf { NextDark }

@Composable
fun NextTheme(tokens: NextTokens = NextDark, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalNextTokens provides tokens, content = content)
}

internal val SAFE_X = 60.dp
internal val CARD_GAP = 24.dp
