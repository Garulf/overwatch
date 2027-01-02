package com.garulf.overwatch.next.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween

internal object NextMotion {
    val cubicOut = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)
    val cubicInOut = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)

    const val FOCUS_MS = 240
    const val SCROLL_MS = 300
    const val NOTICE_MS = 220
    const val HANDOFF_MS = 450
    const val BIAS_MS = 400
    const val SLIDE_FADE_MS = 900
    const val LOGO_MS = 450
    const val LOGO_DELAY_MS = 150
    const val SLIDE_HOLD_MS = 9_000L
    const val PUSH_MS = 14_000L
    const val PUSH_SCALE = 0.06f

    fun <T> focus(instant: Boolean): TweenSpec<T> = tween(if (instant) 0 else FOCUS_MS, easing = cubicOut)

    fun <T> scroll(instant: Boolean): TweenSpec<T> = tween(if (instant) 0 else SCROLL_MS, easing = cubicOut)

    fun <T> notice(instant: Boolean): TweenSpec<T> = tween(if (instant) 0 else NOTICE_MS, easing = cubicOut)

    fun <T> handoff(instant: Boolean): TweenSpec<T> = tween(if (instant) 0 else HANDOFF_MS, easing = cubicInOut)
}
