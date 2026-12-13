package com.garulf.overwatch.status

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.R
import com.garulf.overwatch.home.Clock
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.OVERSCAN_END_INSET
import com.garulf.overwatch.home.TOP_BAR_HEIGHT
import com.garulf.overwatch.home.WeatherGlyph
import com.garulf.overwatch.home.bellIcon
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.home.networkIcon
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.weather.weatherKind
import kotlin.math.roundToInt

@Composable
internal fun StatusStrip(
    settings: StatusSettings,
    items: List<Indicator>,
    visible: VisibleItems,
    network: NetworkKind,
    weather: WeatherState?,
    unread: Int,
    inset: Float = 0f,
) {
    val system = if (weather?.forecast == null) visible.system - SystemItem.WEATHER else visible.system
    val any = system.isNotEmpty() || visible.indicators.isNotEmpty()
    val opacity by animateFloatAsState(if (any) settings.opacity / 100f else 0f, tween(200))
    Row(
        Modifier.fillMaxWidth().height(TOP_BAR_HEIGHT)
            .background(Color(0xFF080F17).copy(alpha = opacity))
            .padding(horizontal = inset.dp + OVERSCAN_END_INSET),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        IndicatorRow(settings, items, visible.indicators, Modifier.weight(1f))
        if (items.isNotEmpty()) {
            Box(Modifier.fade(visible.indicators.isNotEmpty() && system.isNotEmpty())
                .padding(horizontal = 5.dp).width(1.dp).height(13.dp).background(Color.White.copy(alpha = 0.35f)))
        }
        settings.systemItems.forEach { item ->
            key(item) {
                Box(Modifier.fade(item in system).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
                    when (item) {
                        SystemItem.NETWORK -> Image(networkIcon(network), null, Modifier.size(16.dp))
                        SystemItem.CLOCK -> Box(Modifier.width(60.dp), contentAlignment = Alignment.CenterEnd) {
                            Clock(rememberMinuteTick().value)
                        }
                        SystemItem.NOTIFICATIONS -> Row(Modifier.width(34.dp), verticalAlignment = Alignment.CenterVertically) {
                            Image(bellIcon, null, Modifier.size(15.dp))
                            if (unread > 0) Label(if (unread > 9) "9+" else unread.toString())
                        }
                        SystemItem.WEATHER -> Row(Modifier.width(52.dp), verticalAlignment = Alignment.CenterVertically) {
                            weather?.forecast?.current?.let {
                                WeatherGlyph(weatherKind(it.code), it.isDay, Modifier.size(17.dp))
                                Label("${it.temperature.roundToInt()}°")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.fade(visible: Boolean): Modifier {
    val opacity by animateFloatAsState(if (visible) 1f else 0f, tween(200))
    return alpha(opacity).then(if (visible) Modifier else Modifier.clearAndSetSemantics {})
}

@Composable
private fun Label(value: String, modifier: Modifier = Modifier) {
    Text(value, color = Color.White, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
internal fun RowScope.HomeIndicators() {
    val runtime = LocalStatusRuntime.current ?: return
    val items by runtime.indicators.collectAsState()
    if (items.isEmpty()) return
    val settings by runtime.settings.collectAsState()
    IndicatorRow(settings, items, items.mapTo(mutableSetOf()) { it.id }, Modifier.weight(1f))
}

@Composable
private fun IndicatorRow(settings: StatusSettings, items: List<Indicator>, visible: Set<String>, modifier: Modifier) {
    if (items.isEmpty()) return
    val context = LocalContext.current
    val paths = remember(context) {
        context.resources.getStringArray(R.array.status_icons).associate { it.substringBefore(':') to it.substringAfter(':') }
    }
    val ordered = remember(settings, items) {
        settings.ordered(items).map { it.configured(settings.overrides[it.id]) }
    }
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.CenterEnd) {
        val slot = maxWidth / items.size
        val padding = ((slot - 16.dp) / 2).coerceIn(0.dp, 5.dp)
        val labels = ordered.count { it.showTitle }
        val labelWidth = if (labels == 0) 0.dp else (maxWidth - 26.dp * items.size) / labels - 3.dp
        Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            ordered.forEach { item ->
                key(item.id) {
                    Row(
                        Modifier.fade(item.id in visible).padding(horizontal = padding),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        val vector = remember(item.icon) { indicatorIcon(item.icon, paths) }
                        Image(vector, item.title, Modifier.size(minOf(slot, 16.dp)), colorFilter = ColorFilter.tint(Color(item.color)))
                        if (item.showTitle && labelWidth >= 24.dp) {
                            Label(item.title, Modifier.widthIn(max = minOf(100.dp, labelWidth)))
                        }
                    }
                }
            }
        }
    }
}

private fun indicatorIcon(icon: String, paths: Map<String, String>): ImageVector {
    val name = icon.removePrefix("mdi:").lowercase().replace('_', '-')
    val path = paths[name] ?: return bellIcon
    return ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply { fill(path, Color.White) }.build()
}
