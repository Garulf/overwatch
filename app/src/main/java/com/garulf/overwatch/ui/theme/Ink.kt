package com.garulf.overwatch.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** The colours that pieces shared by both interfaces write and draw with. Each interface supplies its own. */
@Immutable
data class Ink(
    val text: Color,
    val soft: Color,
    val label: Color,
    val idle: Color,
    val muted: Color,
    val faint: Color,
    val icon: Color,
    val timestamp: Color,
    val page: Color,
    val pane: Color,
    val panel: Color,
    val card: Color,
    val line: Color,
    val track: Color,
    val focusedTrack: Color,
    val slate: Color,
    /** The light page that signal colours have to show up on, or null for a dark one. */
    val paper: Color? = null,
)

internal val BigPictureInk = Ink(
    text = OverwatchColors.Text,
    soft = OverwatchColors.Soft,
    label = OverwatchColors.MenuLabel,
    idle = OverwatchColors.MenuIdle,
    muted = OverwatchColors.Muted,
    faint = OverwatchColors.Dim,
    icon = OverwatchColors.MenuIcon,
    timestamp = OverwatchColors.Timestamp,
    page = OverwatchColors.Deep,
    pane = Color(0xFF1A1C21),
    panel = OverwatchColors.Band,
    card = OverwatchColors.MenuRaised,
    line = OverwatchColors.Segment,
    track = OverwatchColors.Card,
    focusedTrack = OverwatchColors.MenuRaised,
    slate = OverwatchColors.Slate,
)

val LocalInk = staticCompositionLocalOf { BigPictureInk }

/** This colour as the page needs it: deepened on a light page until it reads as text. */
@Composable
internal fun Color.onPage(): Color = LocalInk.current.paper?.let { readableOn(it) } ?: this

private const val TEXT_CONTRAST = 4.5f
private const val DEEPENING_STEPS = 20

internal fun Color.readableOn(paper: Color): Color =
    (0..DEEPENING_STEPS)
        .map { lerp(this, Color.Black, it / DEEPENING_STEPS.toFloat()) }
        .firstOrNull { contrast(it, paper) >= TEXT_CONTRAST } ?: Color.Black

internal fun contrast(a: Color, b: Color): Float {
    val lights = listOf(a.luminance(), b.luminance())
    return (lights.max() + 0.05f) / (lights.min() + 0.05f)
}
