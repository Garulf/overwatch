package com.garulf.overwatch.settings.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import com.garulf.overwatch.ui.LocalLowEffects
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val EXIT_MS = 80
private const val ENTER_MS = 320
private const val ENTER_SHIFT = 0.12f
private val ExitEasing = CubicBezierEasing(0.6f, 0f, 1f, 1f)
private val EnterEasing = CubicBezierEasing(0f, 0f, 0.1f, 1f)

/**
 * Steam's settings page change: the old pane fades out, then the new one fades in while sliding
 * 12% of its height from the direction of travel. [shown] lags the selection by the 80 ms exit.
 */
@Stable
internal class PageChange(initial: SettingsCategory, private val scope: CoroutineScope) {
    var shown by mutableStateOf(initial)
        private set
    val alpha = Animatable(1f)
    val shift = Animatable(0f)

    suspend fun run(target: SettingsCategory, instant: Boolean) {
        if (shown == target) return
        if (instant) return finish(target)
        val down = target.ordinal > shown.ordinal
        alpha.animateTo(0f, tween(EXIT_MS, easing = ExitEasing))
        shown = target
        shift.snapTo(if (down) ENTER_SHIFT else -ENTER_SHIFT)
        coroutineScope {
            launch { shift.animateTo(0f, tween(ENTER_MS, easing = EnterEasing)) }
            alpha.animateTo(1f, tween(ENTER_MS, easing = EnterEasing))
        }
    }

    /** Shows [target] at once, cutting short a change in progress. */
    fun finish(target: SettingsCategory) {
        shown = target
        scope.launch {
            alpha.snapTo(1f)
            shift.snapTo(0f)
        }
    }
}

@Composable
internal fun rememberPageChange(selected: SettingsCategory): PageChange {
    val scope = rememberCoroutineScope()
    val page = remember { PageChange(selected, scope) }
    val instant = LocalLowEffects.current
    LaunchedEffect(selected) { page.run(selected, instant) }
    return page
}

internal fun Modifier.pageChange(page: PageChange): Modifier = graphicsLayer {
    alpha = page.alpha.value
    translationY = page.shift.value * size.height
    compositingStrategy = CompositingStrategy.ModulateAlpha
}
