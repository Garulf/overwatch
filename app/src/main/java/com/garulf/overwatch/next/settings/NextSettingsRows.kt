package com.garulf.overwatch.next.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.LocalAccent

private const val RAISED_ALPHA = 0.07f
private val ROW_HEIGHT = 40.dp
private val ROW_CORNER = 6.dp
private val BAR = 3.dp
private val TOGGLE_WIDTH = 32.dp
private val TOGGLE_HEIGHT = 18.dp
private val KNOB = 14.dp
private val VALUE_WIDTH = 260.dp
private val TRACK_HEIGHT = 3.dp
private val THUMB = 14.dp
private val DESTRUCTIVE = Color(0xFFDE3618)

/** The focused line of a list: a raised surface with an accent bar along its left edge. */
@Composable
internal fun Modifier.nextRowFocus(focused: Boolean): Modifier = nextRowSurface(lit = focused, bar = focused)

@Composable
internal fun Modifier.nextRowSurface(lit: Boolean, bar: Boolean): Modifier {
    if (!lit) return this
    val surface = LocalNextTokens.current.screen.copy(alpha = RAISED_ALPHA)
    val accent = LocalAccent.current
    return drawBehind {
        val corner = CornerRadius(ROW_CORNER.toPx())
        drawRoundRect(surface, cornerRadius = corner)
        if (bar) clipRect(right = BAR.toPx()) { drawRoundRect(accent, cornerRadius = corner) }
    }
}

@Composable
internal fun NextSettingLayout(
    title: String,
    subtitle: String?,
    focused: Boolean,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit = {},
    end: @Composable RowScope.() -> Unit,
) {
    val tokens = LocalNextTokens.current
    Row(
        modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            BasicText(title, style = NextType.item.copy(color = tokens.screen))
            if (subtitle != null) {
                BasicText(
                    subtitle,
                    style = NextType.body.copy(color = if (focused) tokens.screen else tokens.dim),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        end()
    }
}

@Composable
internal fun NextSettingValue(value: String, focused: Boolean) {
    val tokens = LocalNextTokens.current
    BasicText(
        value,
        style = NextType.body.copy(color = if (focused) tokens.screen else tokens.dim, textAlign = TextAlign.End),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = VALUE_WIDTH),
    )
}

@Composable
internal fun NextSettingChoice(value: String, focused: Boolean, leading: @Composable () -> Unit) {
    val tokens = LocalNextTokens.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        leading()
        NextSettingValue(value, focused)
        NextIcon(NextGlyph.CARET_DOWN, if (focused) tokens.screen else tokens.dim, size = 12.dp)
    }
}

@Composable
internal fun NextSectionHeader(text: String, first: Boolean) {
    BasicText(
        text,
        style = NextType.action.copy(color = LocalNextTokens.current.dim),
        modifier = Modifier.padding(start = 16.dp, top = if (first) 0.dp else 20.dp, bottom = 6.dp).semantics { heading() },
    )
}

@Composable
internal fun nextFieldTextStyle(): TextStyle = NextType.action.copy(color = LocalNextTokens.current.screen)

@Composable
internal fun Modifier.nextFieldSurface(focused: Boolean): Modifier {
    val shape = RoundedCornerShape(ROW_CORNER)
    val outline = if (focused) LocalAccent.current else LocalNextTokens.current.line
    return background(LocalNextTokens.current.screen.copy(alpha = RAISED_ALPHA), shape).border(1.5.dp, outline, shape)
}

@Composable
internal fun NextToggle(on: Boolean, modifier: Modifier = Modifier) {
    val tokens = LocalNextTokens.current
    val accent = LocalAccent.current
    val position by animateFloatAsState(if (on) 1f else 0f, NextMotion.focus(LocalLowEffects.current), label = "nextToggle")
    Spacer(
        modifier.size(TOGGLE_WIDTH, TOGGLE_HEIGHT).drawBehind {
            drawRoundRect(lerp(tokens.line, accent, position), size = size, cornerRadius = CornerRadius(size.height / 2))
            val inset = (size.height - KNOB.toPx()) / 2
            val travel = size.width - KNOB.toPx() - 2 * inset
            drawCircle(
                color = lerp(tokens.dim, tokens.room, position),
                radius = KNOB.toPx() / 2,
                center = Offset(inset + KNOB.toPx() / 2 + travel * position, size.height / 2),
            )
        },
    )
}

@Composable
internal fun Modifier.nextDialogSurface(): Modifier = background(LocalNextTokens.current.seat, RoundedCornerShape(14.dp))

@Composable
internal fun NextDialogTitle(text: String) {
    BasicText(text, style = NextType.row.copy(color = LocalNextTokens.current.screen))
}

@Composable
internal fun NextDialogText(text: String) {
    BasicText(text, style = NextType.body.copy(color = LocalNextTokens.current.dim))
}

@Composable
internal fun NextDialogButton(label: String, focused: Boolean, destructive: Boolean, modifier: Modifier = Modifier) {
    val tokens = LocalNextTokens.current
    val fill = when {
        !focused -> tokens.line
        destructive -> DESTRUCTIVE
        else -> LocalAccent.current
    }
    val ink = when {
        !focused -> tokens.screen
        destructive -> Color.White
        else -> tokens.room
    }
    Box(modifier.height(36.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
        BasicText(
            label,
            style = NextType.action.copy(color = ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

/** A value on a line between two ends, with its name and size above. [modifier] brings its focus and keys. */
@Composable
internal fun NextSlider(
    title: String,
    value: String,
    hint: String,
    fraction: Float,
    reset: Float,
    focused: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalNextTokens.current
    val accent = LocalAccent.current
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(title, style = NextType.item.copy(color = tokens.screen), modifier = Modifier.weight(1f))
            if (focused) BasicText(hint, style = NextType.meta.copy(color = tokens.dim))
            BasicText(value, style = NextType.body.copy(color = if (focused) tokens.screen else tokens.dim))
        }
        Spacer(
            Modifier.fillMaxWidth().height(THUMB).drawBehind {
                val radius = THUMB.toPx() / 2
                val track = TRACK_HEIGHT.toPx()
                fun position(at: Float) = Offset(radius + (size.width - 2 * radius) * at, size.height / 2)
                drawLine(if (focused) tokens.dim.copy(alpha = 0.4f) else tokens.line, position(0f), position(1f), track, StrokeCap.Round)
                drawLine(accent, position(0f), position(fraction), track, StrokeCap.Round)
                drawCircle(tokens.dim, track, position(reset))
                drawCircle(if (focused) tokens.screen else tokens.dim, if (focused) radius else radius * 0.7f, position(fraction))
            },
        )
    }
}
