package com.garulf.overwatch.next.stage

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import com.garulf.overwatch.home.BackdropSource
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextTheme
import com.garulf.overwatch.ui.LocalLowEffects
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

private class SceneLayer(val scene: NextScene) {
    val alpha = Animatable(0f)
}

/** The full-screen picture behind Home: [hero] shows the art itself, otherwise it only lights the room. */
@Composable
internal fun NextStage(scene: NextScene?, hero: Boolean, lowEffects: Boolean, modifier: Modifier = Modifier) {
    val tokens = LocalNextTokens.current
    val heroAmount by animateFloatAsState(if (hero) 1f else 0f, NextMotion.handoff(lowEffects), label = "stageHero")
    val push = rememberPush(active = hero && !lowEffects)
    var layers by remember { mutableStateOf(emptyList<SceneLayer>()) }
    LaunchedEffect(scene) {
        if (scene == null || layers.lastOrNull()?.scene === scene) return@LaunchedEffect
        val outgoing = layers.lastOrNull()
        outgoing?.alpha?.snapTo(1f)
        val incoming = SceneLayer(scene)
        layers = listOfNotNull(outgoing, incoming)
        val duration = when {
            lowEffects -> 0
            hero -> NextMotion.SLIDE_FADE_MS
            else -> NextMotion.BIAS_MS
        }
        incoming.alpha.animateTo(1f, tween(duration, easing = LinearEasing))
        layers = listOf(incoming)
    }
    Spacer(
        modifier.fillMaxSize().clipToBounds().drawBehind {
            if (layers.firstOrNull()?.alpha?.value != 1f) drawRect(tokens.room)
            layers.forEach { drawScene(it.scene, it.alpha.value, heroAmount, push.floatValue, tokens.fanartOpacity) }
        },
    )
}

private fun DrawScope.drawScene(scene: NextScene, alpha: Float, heroAmount: Float, push: Float, resting: Float) {
    val fanart = scene.fanart
    if (fanart == null || heroAmount < 1f) drawFilling(scene.lights.room, alpha)
    if (fanart == null) return
    scale(lerp(1f, push, heroAmount)) { drawFilling(fanart, alpha * lerp(resting, 1f, heroAmount)) }
    if (heroAmount > 0f) drawFilling(scene.lights.veil, alpha * heroAmount)
}

private fun DrawScope.drawFilling(image: ImageBitmap, alpha: Float) {
    val fit = maxOf(size.width / image.width, size.height / image.height)
    val width = (size.width / fit).roundToInt().coerceIn(1, image.width)
    val height = (size.height / fit).roundToInt().coerceIn(1, image.height)
    drawImage(
        image = image,
        srcOffset = IntOffset((image.width - width) / 2, (image.height - height) / 2),
        srcSize = IntSize(width, height),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}

/** Reads [art] here, so moving between cards redraws the light without recomposing the rest of the page. */
@Composable
internal fun LitStage(art: () -> BackdropSource?, hero: Boolean, loader: NextSceneLoader, lowEffects: Boolean) {
    val scene by rememberScene(art(), loader, lowEffects)
    NextStage(scene, hero, lowEffects)
}

/** A room lit by the accent colour alone. */
@Composable
internal fun AccentStage(loader: NextSceneLoader) {
    NextTheme { LitStage(art = { null }, hero = false, loader = loader, lowEffects = LocalLowEffects.current) }
}

@Composable
private fun rememberPush(active: Boolean): FloatState {
    val scale = remember { mutableFloatStateOf(1f) }
    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var last = withInfiniteAnimationFrameMillis { it }
        while (true) {
            withInfiniteAnimationFrameMillis { now ->
                elapsed += now - last
                last = now
                scale.floatValue = pushScale(elapsed)
            }
        }
    }
    return scale
}

internal fun pushScale(elapsedMs: Long): Float =
    1f + NextMotion.PUSH_SCALE * (1f - cos(PI * elapsedMs / NextMotion.PUSH_MS).toFloat()) / 2f
