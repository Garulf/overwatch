package com.garulf.overwatch.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text
import com.garulf.overwatch.ui.split.ShineSweep
import com.garulf.overwatch.ui.split.drawShine
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SteamMenuEasing
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

const val CAPSULE_OUTLINE_ALPHA = 0.6f
private const val PULSE_LOW_ALPHA = 0.24f
private const val PULSE_HALF_MS = 600
private const val PULSE_CYCLES = 20
private const val ENTRANCE_MS = 400
private const val GLOW_FADE_MS = 400
private const val SHINE_SWEEP_MS = 1_000
private const val UNFOCUSED_DIM = 0.1f
private val ENTRANCE_WIDTH = 9.dp
val CAPSULE_BADGE_INSET = 3.dp
private val BADGE_HEIGHT = 15.75.dp
private val BadgeShape = RoundedCornerShape(7.5.dp)
private val ShineHighlight = Color.White.copy(alpha = 0.3f)
private val CssEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
private val CssEaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/** How a capsule reacts to focus: its scale and timing, shadows, and which extras it plays. */
class CapsuleLook(
    val focusedScale: Float,
    val scaleInMs: Int,
    val scaleOutMs: Int,
    val scaleEasing: Easing,
    val restShadow: RectShadow?,
    val focusShadow: RectShadow,
    val dimUnfocused: Boolean,
    val outlineEntrance: Boolean,
    val extras: Boolean,
)

/** Steam's library capsule: 1.053 scale, outline entrance and pulse, shine, glow, dimmed when unfocused. */
val LibraryCapsule = CapsuleLook(
    focusedScale = 1.053f,
    scaleInMs = 300,
    scaleOutMs = 100,
    scaleEasing = SteamMenuEasing,
    restShadow = RectShadow(Color.Black.copy(alpha = 0.25f), 7.5.dp, offset = DpOffset(0.dp, 3.dp)),
    focusShadow = RectShadow(Color.Black.copy(alpha = 0.5f), 18.dp, offset = DpOffset(0.dp, 12.dp)),
    dimUnfocused = true,
    outlineEntrance = true,
    extras = true,
)

/** Steam's search result tile: a 1.03 scale and a shadow, nothing else. */
val SearchTile = CapsuleLook(
    focusedScale = 1.03f,
    scaleInMs = 600,
    scaleOutMs = 100,
    scaleEasing = CubicBezierEasing(0f, 0.73f, 0.48f, 1f),
    restShadow = null,
    focusShadow = RectShadow(Color.Black.copy(alpha = 0.32f), 12.dp, offset = DpOffset(0.dp, 9.dp)),
    dimUnfocused = false,
    outlineEntrance = false,
    extras = false,
)

/** Animation state of one capsule. Every value is read only while drawing, so focus never recomposes per frame. */
@Stable
class CapsuleFocusState internal constructor(internal val look: CapsuleLook) {
    internal val scale = Animatable(1f)
    internal val entrance = Animatable(0f)
    internal val pulse = Animatable(CAPSULE_OUTLINE_ALPHA)
    internal val glow = Animatable(0f)
    internal val shine = ShineSweep()

    val currentScale: Float get() = scale.value
    val outlineAlpha: Float get() = if (entrance.value < 1f) CAPSULE_OUTLINE_ALPHA * entrance.value else pulse.value
    val outlineProgress: Float get() = entrance.value
    val glowAlpha: Float get() = glow.value
    val shineAlpha: Float get() = shine.visibility

    internal suspend fun react(focused: Boolean, lowEffects: Boolean) = coroutineScope {
        val playExtras = look.extras && !lowEffects
        if (!focused) {
            entrance.snapTo(0f)
            pulse.snapTo(CAPSULE_OUTLINE_ALPHA)
            glow.snapTo(0f)
            shine.hide()
            scale.animateTo(1f, tween(look.scaleOutMs, easing = look.scaleEasing))
            return@coroutineScope
        }
        launch { scale.animateTo(look.focusedScale, tween(look.scaleInMs, easing = look.scaleEasing)) }
        launch {
            if (look.outlineEntrance) {
                entrance.snapTo(0f)
                entrance.animateTo(1f, tween(ENTRANCE_MS, easing = CssEase))
            } else {
                entrance.snapTo(1f)
            }
            if (playExtras) breathe()
        }
        if (playExtras) {
            launch { glow.animateTo(1f, tween(GLOW_FADE_MS, easing = CssEaseInOut)) }
            launch { shine.play(SHINE_SWEEP_MS) }
        }
    }

    private suspend fun breathe() {
        repeat(PULSE_CYCLES) {
            pulse.animateTo(PULSE_LOW_ALPHA, tween(PULSE_HALF_MS, easing = CssEaseInOut))
            pulse.animateTo(CAPSULE_OUTLINE_ALPHA, tween(PULSE_HALF_MS, easing = CssEaseInOut))
        }
    }
}

@Composable
fun rememberCapsuleFocus(focused: Boolean, look: CapsuleLook = LibraryCapsule): CapsuleFocusState {
    val state = remember(look) { CapsuleFocusState(look) }
    val lowEffects = LocalLowEffects.current
    LaunchedEffect(state, focused, lowEffects) { state.react(focused, lowEffects) }
    return state
}

/** The capsule's focus scale, applied in its layer from the centre. */
fun Modifier.capsuleScale(state: CapsuleFocusState): Modifier = graphicsLayer {
    val scale = state.scale.value
    scaleX = scale
    scaleY = scale
}

/**
 * Everything a capsule draws for focus: shadow and tinted [glow] behind it, the unfocused dim, the
 * shine and the outline over it. The outline is square, 1.5 dp out, white at 60%.
 */
fun Modifier.capsuleDecor(state: CapsuleFocusState, focused: Boolean, glow: State<Color>? = null): Modifier =
    drawWithCache {
        val look = state.look
        val rest = look.restShadow?.let { fadingShadowPainter(it) }
        val lifted = fadingShadowPainter(look.focusShadow)
        val halo = glow?.value?.takeIf { it.alpha > 0f }?.let { glowHalo(it) }
        val outset = FOCUS_OUTLINE_OUTSET.toPx()
        val thin = FOCUS_OUTLINE_WIDTH.toPx()
        val thick = ENTRANCE_WIDTH.toPx()
        onDrawWithContent {
            if (focused) {
                halo?.invoke(this, state.glow.value)
                lifted(1f)
            } else {
                rest?.invoke(this, 1f)
            }
            drawContent()
            if (!focused && look.dimUnfocused) drawRect(Color.Black, alpha = UNFOCUSED_DIM)
            if (focused) {
                val width = lerp(thick, thin, state.entrance.value)
                val ring = outlineRect(size, outset, width)
                drawRect(Color.White, ring.topLeft, ring.size, alpha = state.outlineAlpha, style = Stroke(width))
            }
        }
    }.drawShine(state.shine, ShineHighlight)

/** A library capsule's whole focus treatment on one node, raised above its neighbours while focused so its halo is not cut. */
@Composable
fun Modifier.capsuleFocus(focused: Boolean, glow: State<Color>? = null, look: CapsuleLook = LibraryCapsule): Modifier {
    val state = rememberCapsuleFocus(focused, look)
    return zIndex(if (focused) 1f else 0f).capsuleScale(state).capsuleDecor(state, focused, glow)
}

/** A secondary capsule badge ("PC", "PLEX"): shown on the focused capsule, bottom right. */
@Composable
fun CapsuleBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.height(BADGE_HEIGHT).background(OverwatchColors.Deep, BadgeShape).padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = color, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.375.sp, maxLines = 1)
    }
}
