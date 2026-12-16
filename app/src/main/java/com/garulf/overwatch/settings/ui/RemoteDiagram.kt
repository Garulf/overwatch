package com.garulf.overwatch.settings.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.garulf.overwatch.remote.RemoteButton as Button
import com.garulf.overwatch.remote.RemoteModel
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

private val symbols = mapOf(
    Button.POWER to "M10 2v7 M5.6 5a7 7 0 1 0 8.8 0",
    Button.INPUT to "M7 3h11v14H7 M1 10h11 M9 6l4 4-4 4",
    Button.STAR to "M10 2L12.5 7 18 8 14 12 15 17.5 10 15 5 17.5 6 12 2 8 7.5 7Z",
    Button.PROFILE to "M7 6a3 3 0 1 0 6 0a3 3 0 1 0-6 0 M3 17q0-5 7-5t7 5Z",
    Button.ASSISTANT to "M7 5a3 3 0 0 1 6 0v4a3 3 0 0 1-6 0Z M4 9a6 6 0 0 0 12 0 M10 15v3",
    Button.DASHBOARD to "M3 6h8m4 0h2 M3 14h2m4 0h8 M11 4h4v4h-4Z M5 12h4v4H5Z",
    Button.BACK to "M3 10h14 M9 4l-6 6 6 6",
    Button.HOME to "M3 9l7-6 7 6v8h-5v-5H8v5H3Z",
    Button.GUIDE to "M3 4h14v12H3Z M7 4v12 M3 10h14",
    Button.MUTE to "M2 8h3l5-4v12l-5-4H2Z M14 8l4 4m0-4-4 4",
    Button.VOLUME_UP to "M4 10h12 M10 4v12",
    Button.VOLUME_DOWN to "M4 10h12",
    Button.CHANNEL_UP to "M5 12l5-5 5 5",
    Button.CHANNEL_DOWN to "M5 8l5 5 5-5",
).mapValues { (_, path) -> PathParser().parsePathString(path).toPath() }

private val iconStroke = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val shellFill = Brush.horizontalGradient(
    0f to OverwatchColors.Muted, .08f to OverwatchColors.MenuLabel,
    .5f to OverwatchColors.Soft, .92f to OverwatchColors.MenuLabel, 1f to OverwatchColors.Muted,
    startX = 0f, endX = 120f,
)

@Composable
internal fun RemoteDiagram(model: RemoteModel, selected: Button?, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val label = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
    }
    val description = if (selected == null) model.label else "${model.label}, ${selected.label}"
    Canvas(modifier.semantics { contentDescription = description }) {
        val height = when (model) {
            RemoteModel.ONN -> 406f
            RemoteModel.CHROMECAST -> 344f
            RemoteModel.STREAMER -> 396f
        }
        val unit = minOf(size.width / 156f, size.height / (height + 12f))
        withTransform({
            translate(center.x, center.y)
            scale(unit, unit, Offset.Zero)
            translate(-60f, -height / 2)
        }) {
            val radius = CornerRadius(if (model == RemoteModel.ONN) 28f else 60f)
            drawRoundRect(Color.Black.copy(alpha = .28f), Offset(0f, 5f), Size(120f, height), radius)
            drawRoundRect(shellFill, Offset.Zero, Size(120f, height), radius)
            drawRoundRect(Color.White.copy(alpha = .6f), Offset.Zero, Size(120f, height), radius, style = Stroke(1.5f))

            fun key(button: Button, x: Int, y: Int, width: Int = 26, h: Int = width, text: String? = null) {
                val active = selected == button
                val fill = if (active) accent else OverwatchColors.Card
                val ink = if (active) OverwatchColors.Deep else Color.White
                val origin = Offset(x - width / 2f, y - h / 2f)
                val bounds = Size(width.toFloat(), h.toFloat())
                val corners = CornerRadius(minOf(h, width) / 2f)
                if (active) drawRoundRect(Color.White, origin, bounds, corners, style = Stroke(5f))
                drawRoundRect(fill, origin, bounds, corners)
                symbols[button]?.let { path ->
                    translate(x - 10f, y - 10f) { drawPath(path, ink, style = iconStroke) }
                }
                if (text != null) {
                    label.color = ink.toArgb()
                    label.textSize = if (text.length > 6) 9f else 11f
                    val baseline = y - (label.ascent() + label.descent()) / 2
                    drawContext.canvas.nativeCanvas.drawText(text, x.toFloat(), baseline, label)
                }
            }

            fun pad(y: Int) {
                directionRing(y.toFloat(), selected, accent)
                key(Button.OK, 60, y, 44, text = "OK")
            }

            fun apps(y: Int) {
                key(Button.YOUTUBE, 33, y, 48, 24, "YouTube")
                key(Button.NETFLIX, 87, y, 48, 24, "Netflix")
            }

            when (model) {
                RemoteModel.ONN -> {
                    key(Button.POWER, 25, 23)
                    key(if (selected == Button.STAR) Button.STAR else Button.INPUT, 95, 23)
                    drawCircle(OverwatchColors.Dim, 2.5f, Offset(60f, 23f))
                    key(Button.PROFILE, 25, 57)
                    key(Button.ASSISTANT, 60, 57, 30)
                    key(Button.DASHBOARD, 95, 57)
                    pad(128)
                    key(Button.BACK, 25, 198)
                    key(Button.HOME, 60, 198)
                    key(Button.GUIDE, 95, 198)
                    key(Button.FREE_TV, 60, 232, 78, 23, "Free TV")
                    key(Button.VOLUME_UP, 25, 268)
                    key(Button.VOLUME_DOWN, 25, 302)
                    key(Button.MUTE, 60, 285)
                    key(Button.CHANNEL_UP, 95, 268)
                    key(Button.CHANNEL_DOWN, 95, 302)
                    apps(340)
                    key(Button.DISNEY, 33, 374, 48, 24, "Disney+")
                    if (selected == Button.HBO) key(Button.HBO, 87, 374, 48, 24, "Max")
                    else key(Button.PARAMOUNT, 87, 374, 48, 24, "P+")
                }
                RemoteModel.CHROMECAST -> {
                    pad(60)
                    key(Button.BACK, 34, 139, 40)
                    key(Button.ASSISTANT, 86, 139, 40)
                    key(Button.HOME, 34, 191, 40)
                    key(Button.MUTE, 86, 191, 40)
                    key(Button.VOLUME_UP, 126, 103, 18, 31)
                    key(Button.VOLUME_DOWN, 126, 137, 18, 31)
                    apps(240)
                    key(Button.POWER, 34, 286)
                    key(Button.INPUT, 86, 286)
                }
                RemoteModel.STREAMER -> {
                    pad(60)
                    key(Button.BACK, 34, 139, 40)
                    key(Button.HOME, 86, 139, 40)
                    key(Button.ASSISTANT, 34, 191, 40)
                    key(Button.MUTE, 34, 243, 40)
                    drawRoundRect(OverwatchColors.Card, Offset(66f, 191f), Size(40f, 52f))
                    key(Button.VOLUME_UP, 86, 191, 40)
                    key(Button.VOLUME_DOWN, 86, 243, 40)
                    apps(292)
                    key(Button.POWER, 34, 338)
                    key(Button.STAR, 86, 338)
                }
            }
        }
    }
}

private fun DrawScope.directionRing(y: Float, selected: Button?, accent: Color) {
    val pivot = Offset(60f, y)
    drawCircle(OverwatchColors.Card, 48f, pivot)
    listOf(Button.RIGHT, Button.DOWN, Button.LEFT, Button.UP).forEachIndexed { i, button ->
        rotate(i * 90f, pivot) {
            val active = button == selected
            if (active) {
                drawArc(accent, -45f, 90f, true, Offset(12f, y - 48f), Size(96f, 96f))
                drawArc(Color.White, -45f, 90f, false, Offset(12f, y - 48f), Size(96f, 96f), style = Stroke(2f))
            }
            drawCircle(if (active) OverwatchColors.Deep else Color.White, 2.8f, Offset(97f, y))
        }
    }
    drawCircle(OverwatchColors.Soft, 25f, pivot)
}
