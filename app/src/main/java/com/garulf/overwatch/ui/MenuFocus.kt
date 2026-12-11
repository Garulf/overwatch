package com.garulf.overwatch.ui

import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import com.garulf.overwatch.ui.theme.SteamFocusEasing

private const val FLASH_MS = 500

/**
 * Steam's menu focus fill: on focus it jumps to [flash] and settles on [settle]; unfocused it shows
 * [idle]. Low effects skips the flash. The fill is read only while drawing, so it never recomposes.
 */
@Composable
fun Modifier.focusFlash(focused: Boolean, flash: Color, settle: Color, idle: Color = Color.Transparent): Modifier {
    val lowEffects = LocalLowEffects.current
    val fill = remember { Animatable(if (focused) settle else idle) }
    LaunchedEffect(focused, flash, settle, idle, lowEffects) {
        when {
            !focused -> fill.snapTo(idle)
            lowEffects -> fill.snapTo(settle)
            else -> {
                fill.snapTo(flash)
                fill.animateTo(settle, tween(FLASH_MS, easing = SteamFocusEasing))
            }
        }
    }
    return drawBehind { drawRect(fill.value) }
}
