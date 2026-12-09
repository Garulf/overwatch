package com.garulf.overwatch.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/**
 * A crossfade that multiplies each draw call by the fade alpha instead of fading an
 * offscreen layer. Android gives every node with an alpha between 0 and 1 its own
 * hardware layer, and under the capsule width animation that layer is reallocated at
 * a new size on every frame.
 */
@Composable
fun <T> FlatCrossfade(
    targetState: T,
    durationMillis: Int,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val transition = updateTransition(targetState, label = "flatCrossfade")
    val shown = remember { ShownStates(listOf(targetState)) }
    shown.states = crossfadeStates(shown.states, transition.currentState, transition.targetState)
    Box(modifier) {
        shown.states.forEach { state ->
            key(state) {
                val alpha by transition.animateFloat({ tween(durationMillis) }, label = "flatCrossfadeAlpha") {
                    if (it == state) 1f else 0f
                }
                Box(Modifier.flatAlpha { alpha }) { content(state) }
            }
        }
    }
}

private class ShownStates<T>(var states: List<T>)

/** States to draw, bottom first: everything still fading plus the target, or only the target once settled. */
internal fun <T> crossfadeStates(shown: List<T>, current: T, target: T): List<T> =
    if (current == target) listOf(target) else (shown + target).distinct()

/** Fades a whole subtree by modulating each draw call; see [FlatCrossfade] for why. */
fun Modifier.flatAlpha(alpha: () -> Float): Modifier = graphicsLayer {
    this.alpha = alpha()
    compositingStrategy = CompositingStrategy.ModulateAlpha
}
