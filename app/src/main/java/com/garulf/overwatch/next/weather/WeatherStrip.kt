package com.garulf.overwatch.next.weather

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.MarginSpec
import com.garulf.overwatch.ui.theme.LocalAccent

private const val FILL_ALPHA = 0.22f
private val LINE = 2.dp
private val DOT = 5.dp
private val DOT_RIM = 2.dp
private val TEXT_LIFT = 21.dp
private val TEXT_DROP = 7.dp

/** Where a strip's curve runs, measured from the top of its columns. */
internal enum class StripShape(val column: Dp, val height: Dp, val curveTop: Dp, val curveBottom: Dp) {
    HOURS(56.dp, 120.dp, 72.dp, 108.dp),
    DAYS(84.dp, 155.dp, 74.dp, 128.dp),
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WeatherStrip(
    title: String,
    moments: List<WeatherMoment>,
    shape: StripShape,
    onFocused: (WeatherMoment) -> Unit,
    modifier: Modifier = Modifier,
    first: FocusRequester = remember { FocusRequester() },
    note: String? = null,
) {
    val tokens = LocalNextTokens.current
    val lows = moments.mapNotNull { it.low }
    val curves = remember(moments) {
        val highs = moments.map { it.temperature }
        if (lows.size == highs.size) temperatureCurves(highs, lows) else temperatureCurves(highs)
    }
    val spec = with(LocalDensity.current) { remember(this) { MarginSpec(SAFE_X.toPx()) } }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = SAFE_X).height(28.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(title, style = NextType.row.copy(color = tokens.screen), modifier = Modifier.weight(1f))
            if (note != null) BasicText(note, style = NextType.meta.copy(color = tokens.dim))
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = SAFE_X),
                modifier = Modifier.fillMaxWidth().height(shape.height).focusGroup(),
            ) {
                itemsIndexed(moments, key = { _, moment -> moment.key }) { index, moment ->
                    WeatherColumn(
                        moment = moment,
                        index = index,
                        curves = curves,
                        shape = shape,
                        onFocused = { onFocused(moment) },
                        modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun WeatherColumn(
    moment: WeatherMoment,
    index: Int,
    curves: List<TemperatureCurve>,
    shape: StripShape,
    onFocused: () -> Unit,
    modifier: Modifier,
) {
    val tokens = LocalNextTokens.current
    var focused by remember { mutableStateOf(false) }
    val plate = RoundedCornerShape(9.dp)
    fun y(curve: TemperatureCurve) = shape.curveBottom - (shape.curveBottom - shape.curveTop) * curve.heights[index]
    Box(
        modifier
            .size(shape.column, shape.height)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .semantics { contentDescription = moment.spoken }
            .focusable()
            .then(if (focused) Modifier.background(tokens.seat, plate).border(LINE, LocalAccent.current, plate) else Modifier),
    ) {
        CurveSegment(index, curves, shape, focused)
        Column(Modifier.fillMaxSize().clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(
                moment.label,
                style = NextType.meta.copy(color = if (focused) tokens.screen else tokens.dim),
                maxLines = 1,
                modifier = Modifier.padding(top = 6.dp),
            )
            NextIcon(moment.glyph, tokens.screen, Modifier.padding(top = 4.dp), size = 20.dp)
        }
        Temperature(moment.temperature, tokens.screen, y(curves.first()) - TEXT_LIFT)
        if (moment.low != null) Temperature(moment.low, tokens.dim, y(curves.last()) + TEXT_DROP)
    }
}

@Composable
private fun Temperature(degrees: Int, color: Color, top: Dp) {
    Box(Modifier.fillMaxWidth().offset(y = top).clearAndSetSemantics {}, contentAlignment = Alignment.TopCenter) {
        BasicText("$degrees°", style = NextType.action.copy(color = color), maxLines = 1)
    }
}

@Composable
private fun CurveSegment(index: Int, curves: List<TemperatureCurve>, shape: StripShape, focused: Boolean) {
    val tokens = LocalNextTokens.current
    val accent = LocalAccent.current
    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            val top = shape.curveTop.toPx()
            val bottom = shape.curveBottom.toPx()
            fun y(height: Float) = bottom - (bottom - top) * height
            val lines = curves.map { it.around(index, size.width, ::y) }
            val points = curves.map { Offset(size.width / 2, y(it.heights[index])) }
            val fill = lines.first().closedAt(size.height).let { below ->
                if (lines.size == 1) below else Path.combine(PathOperation.Difference, below, lines.last().closedAt(size.height))
            }
            val shade = Brush.verticalGradient(listOf(accent.copy(alpha = FILL_ALPHA), Color.Transparent), top, size.height)
            val stroke = Stroke(LINE.toPx(), cap = StrokeCap.Round)
            val colors = listOf(accent, tokens.dim)
            onDrawBehind {
                clipRect {
                    if (!focused) drawPath(fill, shade)
                    lines.indices.reversed().forEach { drawPath(lines[it], colors[it], style = stroke) }
                }
                if (focused) {
                    points.indices.reversed().forEach {
                        drawCircle(tokens.seat, (DOT + DOT_RIM).toPx(), points[it])
                        drawCircle(colors[it], DOT.toPx(), points[it])
                    }
                }
            }
        },
    )
}

private fun Path.closedAt(bottom: Float): Path {
    val bounds = getBounds()
    val line = this
    return Path().apply {
        addPath(line)
        lineTo(bounds.right, bottom)
        lineTo(bounds.left, bottom)
        close()
    }
}

private val WeatherMoment.spoken: String
    get() = if (low == null) "$spokenTime, $outlook, $temperature degrees" else "$spokenTime, $outlook, high $temperature, low $low degrees"
