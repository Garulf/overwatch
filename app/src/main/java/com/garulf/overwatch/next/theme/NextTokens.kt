package com.garulf.overwatch.next.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.ui.theme.Ink
import com.garulf.overwatch.ui.theme.LocalInk
import com.garulf.overwatch.ui.theme.readableOn

@Immutable
data class NextTokens(
    val room: Color,
    val seat: Color,
    val screen: Color,
    val dim: Color,
    val line: Color,
    val track: Color,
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
    track = Color(0xFF2C2F3A),
    glowOpacity = 1f,
    fanartOpacity = 0.30f,
    light = false,
)

val NextLight = NextTokens(
    room = Color(0xFFEDEFF3),
    seat = Color(0xFFFBFCFE),
    screen = Color(0xFF1B1D25),
    dim = Color(0xFF555966),
    line = Color(0xFFD3D7E0),
    track = Color(0xFFABB1C0),
    glowOpacity = 0.55f,
    fanartOpacity = 0.15f,
    light = true,
)

val LocalNextTokens = staticCompositionLocalOf { NextDark }

/** The accent as text and fills need it: a light room takes a deeper shade. */
internal fun NextTokens.accent(color: Color): Color = if (light) color.readableOn(room) else color

private fun NextTokens.ink() = Ink(
    text = screen,
    soft = screen,
    label = screen,
    idle = dim,
    muted = dim,
    faint = dim,
    icon = dim,
    timestamp = dim,
    page = room,
    pane = room,
    panel = seat,
    card = seat,
    line = line,
    track = line,
    focusedTrack = line,
    slate = room,
    paper = room.takeIf { light },
)

@Composable
fun NextTheme(content: @Composable () -> Unit) {
    val tokens = LocalNextTokens.current
    CompositionLocalProvider(LocalInk provides remember(tokens) { tokens.ink() }, content = content)
}

internal val SAFE_X = 60.dp
internal val CARD_GAP = 24.dp
