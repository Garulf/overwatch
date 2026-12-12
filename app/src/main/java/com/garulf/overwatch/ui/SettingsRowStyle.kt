package com.garulf.overwatch.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SteamFocusEasing

val SettingsListFill = Color(0xFF2B2D33)
val SettingsPaneFill = Color(0xFF1A1C21)
val RowCardFill = Color(0xFF23262E)
val RowCardFocusedFill = Color(0xFF383A41)
val RowLabel = Color(0xFFDCDEDF)
val RowDescription = Color(0xFFB8BCBF)

private val RowRadius = 1.5.dp
private const val ROW_FOCUS_MS = 500

/** Steam's settings row card: the fill eases to the focused shade in the draw phase only. */
@Composable
fun Modifier.settingsRowCard(focused: Boolean): Modifier {
    val instant = LocalLowEffects.current
    val fill by animateColorAsState(
        targetValue = if (focused) RowCardFocusedFill else RowCardFill,
        animationSpec = if (instant) snap() else tween(ROW_FOCUS_MS, easing = SteamFocusEasing),
        label = "rowFill",
    )
    return drawBehind { drawRoundRect(fill, cornerRadius = CornerRadius(RowRadius.toPx())) }
}

private val ToggleWidth = 28.5.dp
private val ToggleHeight = 16.5.dp
private val ToggleEndMargin = 3.dp
private val KnobShadowBlur = 3.75.dp
private val KnobRingWidth = 1.5.dp
private val ToggleOffTrack = Color.White.copy(alpha = 0.15f)
private val ToggleHalo = Color(0xFF8B929A)
private val KnobRing = Color(0xFF67707B)
private val KnobShadow = Color.Black.copy(alpha = 0.35f)
private const val HALO_WIDTH = 1.2f
private const val HALO_HEIGHT = 1.32f
private const val TOGGLE_MS = 200
private val ToggleOvershoot = CubicBezierEasing(0.1f, 0.12f, 0.53f, 1.72f)

/** Steam's toggle; "on" is the profile accent. Drawn in one draw block so the slide never recomposes. */
@Composable
fun SettingsToggle(on: Boolean, rowFocused: Boolean, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val instant = LocalLowEffects.current
    val progress by animateFloatAsState(
        targetValue = if (on) 1f else 0f,
        animationSpec = if (instant) snap() else tween(TOGGLE_MS, easing = ToggleOvershoot),
        label = "toggle",
    )
    val offTrack = if (rowFocused) RowCardFill else ToggleOffTrack
    Spacer(
        modifier
            .padding(end = ToggleEndMargin)
            .size(ToggleWidth, ToggleHeight)
            .drawBehind {
                if (rowFocused) drawHalo()
                val pill = CornerRadius(size.height / 2)
                drawRoundRect(offTrack, cornerRadius = pill)
                val knob = size.height
                val knobLeft = (size.width - knob) * progress
                drawRoundRect(
                    accent.copy(alpha = accent.alpha * progress.coerceIn(0f, 1f)),
                    size = Size((knobLeft + knob).coerceAtMost(size.width), size.height),
                    cornerRadius = pill,
                )
                drawKnob(Offset(knobLeft + knob / 2, size.height / 2), knob / 2, ring = rowFocused)
            },
    )
}

private fun DrawScope.drawHalo() {
    val halo = Size(size.width * HALO_WIDTH, size.height * HALO_HEIGHT)
    drawRoundRect(
        ToggleHalo,
        topLeft = Offset((size.width - halo.width) / 2, (size.height - halo.height) / 2),
        size = halo,
        cornerRadius = CornerRadius(halo.height / 2),
    )
}

private fun DrawScope.drawKnob(centre: Offset, radius: Float, ring: Boolean) {
    val blur = KnobShadowBlur.toPx()
    drawCircle(
        Brush.radialGradient(
            0f to KnobShadow,
            radius / (radius + blur) to KnobShadow,
            1f to Color.Transparent,
            center = centre,
            radius = radius + blur,
        ),
        radius = radius + blur,
        center = centre,
    )
    drawCircle(Color.White, radius, centre)
    if (ring) {
        val width = KnobRingWidth.toPx()
        drawCircle(KnobRing, radius - width / 2, centre, style = Stroke(width))
    }
}

private val SwitchOff = Color(0xFF9AA4AE)

@Composable
fun SwitchThumb(on: Boolean, offTrack: Color = OverwatchColors.Deep) {
    Box(
        modifier = Modifier
            .size(width = 28.dp, height = 15.dp)
            .background(if (on) LocalAccent.current else offTrack, CircleShape)
            .padding(2.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(11.dp).background(if (on) Color.White else SwitchOff, CircleShape))
    }
}
