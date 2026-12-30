package com.garulf.overwatch.next.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.LocalAccent

private const val FOCUS_ZOOM = 0.08f
private val RING = 2.dp
private val LABEL_GAP = 7.dp
private val LABEL_DROP = 7.dp

/** The space a row keeps under its cards for the focused one's label. */
internal val CARD_LABEL_HEIGHT = 48.dp

@Composable
internal fun NextCard(
    shape: NextShape,
    title: String,
    subtitle: String?,
    focused: Boolean,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
    labelled: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val lowEffects = LocalLowEffects.current
    val accent = LocalAccent.current
    val focus by animateFloatAsState(if (focused) 1f else 0f, NextMotion.focus(lowEffects), label = "nextCard")
    Column(Modifier.width(shape.width)) {
        Box(
            modifier
                .size(shape.width, shape.height)
                .graphicsLayer {
                    val zoom = if (lowEffects) 1f else 1f + FOCUS_ZOOM * focus
                    scaleX = zoom
                    scaleY = zoom
                }
                .focusRing(accent, shape.corner) { focus },
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(shape.corner))
                    .background(LocalNextTokens.current.seat),
            ) {
                content()
                if (progress > 0f) CardProgress(progress, Modifier.align(Alignment.BottomCenter))
            }
        }
        AnimatedVisibility((focused && shape != NextShape.THUMBNAIL) || labelled, enter = fadeIn(NextMotion.focus(lowEffects)), exit = fadeOut(NextMotion.focus(lowEffects))) {
            CardLabel(title, subtitle, shape.labelWidth, lit = focused, Modifier.graphicsLayer { translationY = LABEL_DROP.toPx() * if (labelled) focus else 1f })
        }
    }
}

/** The outline a focused card has, for things that are not a [NextCard]. */
@Composable
internal fun Modifier.nextFocusRing(focused: Boolean, corner: Dp): Modifier {
    val strength by animateFloatAsState(if (focused) 1f else 0f, NextMotion.focus(LocalLowEffects.current), label = "nextFocusRing")
    return focusRing(LocalAccent.current, corner) { strength }
}

private fun Modifier.focusRing(color: Color, corner: Dp, strength: () -> Float) = drawWithContent {
    drawContent()
    if (strength() == 0f) return@drawWithContent
    val stroke = RING.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(-stroke / 2, -stroke / 2),
        size = Size(size.width + stroke, size.height + stroke),
        cornerRadius = CornerRadius(corner.toPx() + stroke / 2),
        style = Stroke(stroke),
        alpha = strength(),
    )
}

@Composable
private fun CardLabel(title: String, subtitle: String?, width: Dp, lit: Boolean, modifier: Modifier) {
    val tokens = LocalNextTokens.current
    Column(modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(width).padding(top = LABEL_GAP)) {
        BasicText(title, style = NextType.action.copy(color = if (lit) tokens.screen else tokens.dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) {
            BasicText(subtitle, style = NextType.meta.copy(color = tokens.dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun CardProgress(progress: Float, modifier: Modifier) {
    val tokens = LocalNextTokens.current
    val accent = LocalAccent.current
    Box(
        modifier
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .fillMaxWidth()
            .height(3.dp)
            .clip(CircleShape)
            .background(tokens.line)
            .drawWithContent { drawRoundRect(accent, size = Size(size.width * progress, size.height), cornerRadius = CornerRadius(size.height / 2)) },
    )
}
