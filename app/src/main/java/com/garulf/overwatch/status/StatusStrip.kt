package com.garulf.overwatch.status

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.R
import com.garulf.overwatch.home.BellGlyph
import com.garulf.overwatch.home.Clock
import com.garulf.overwatch.home.NetworkGlyph
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.OVERSCAN_END_INSET
import com.garulf.overwatch.home.ProfileAvatar
import com.garulf.overwatch.home.RemoteIndicator
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.home.SearchGlyph
import com.garulf.overwatch.home.TOP_BAR_HEIGHT
import com.garulf.overwatch.home.TopBarSlot
import com.garulf.overwatch.home.WeatherReading
import com.garulf.overwatch.home.bellIcon
import com.garulf.overwatch.home.clockEndPadding
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.next.status.NEXT_STATUS_FADE
import com.garulf.overwatch.next.status.NextStatusFrame
import com.garulf.overwatch.next.status.NextStatusItem
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.LocalInk
import com.garulf.overwatch.ui.theme.color
import com.garulf.overwatch.ui.theme.onPage
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.home.UpdateGlyph

data class SystemReadings(
    val network: NetworkKind,
    val weather: WeatherState? = null,
    val unread: Int = 0,
    val remote: RemoteStatus? = null,
    val profile: Profile? = null,
    val updatePending: Boolean = false,
    val track: String? = null,
    val syncing: Boolean = false,
)

@Composable
internal fun StatusStrip(
    settings: StatusSettings,
    items: List<Indicator>,
    visible: VisibleItems,
    readings: SystemReadings,
    inset: Float = 0f,
) {
    val current = readings.weather?.forecast?.current
    val system = if (current == null) visible.system - SystemItem.WEATHER else visible.system
    val any = system.isNotEmpty() || visible.indicators.isNotEmpty()
    val opacity = animateFloatAsState(if (any) settings.opacity / 100f else 0f, tween(200))
    val slots = settings.systemItems.filter { settings.canShow(it, readings) }
    val next = interfaceStyle() == InterfaceStyle.NEXT
    val accent = readings.profile?.accent?.color ?: LocalAccent.current
    StripFrame(next, opacity, inset.dp, accent) {
        IndicatorRow(settings, items, visible.indicators, Modifier.weight(1f))
        slots.forEach { item ->
            key(item) {
                val shown = Modifier.fade(item in system)
                when {
                    item == SystemItem.MUSIC -> readings.track?.let { TrackLabel(it, shown) }
                    item == SystemItem.SYNC -> SyncSpinner(shown, visible = item in system)
                    next -> NextStatusItem(item, readings, shown)
                    else -> BigPictureItem(item, readings, shown, last = item == slots.last())
                }
            }
        }
    }
}

/** How much of the strip's height is only its shade fading out, with nothing to keep clear of. */
@Composable
internal fun statusFade(): Dp = if (interfaceStyle() == InterfaceStyle.NEXT) NEXT_STATUS_FADE else 0.dp

@Composable
private fun StripFrame(next: Boolean, opacity: State<Float>, inset: Dp, accent: Color, content: @Composable RowScope.() -> Unit) {
    if (next) {
        NextStatusFrame({ opacity.value }, inset, accent, content)
        return
    }
    Row(
        Modifier.fillMaxWidth().height(TOP_BAR_HEIGHT)
            .background(Color(0xFF080F17).copy(alpha = opacity.value))
            .padding(start = inset, end = inset + OVERSCAN_END_INSET),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
        content = content,
    )
}

@Composable
private fun BigPictureItem(item: SystemItem, readings: SystemReadings, shown: Modifier, last: Boolean) {
    when (item) {
        SystemItem.SEARCH -> TopBarSlot(shown) { SearchGlyph(focused = false) }
        SystemItem.REMOTE -> TopBarSlot(shown) { readings.remote?.let { RemoteIndicator(it, focused = false) } }
        SystemItem.UPDATE -> TopBarSlot(shown) { UpdateGlyph(focused = false) }
        SystemItem.NOTIFICATIONS -> TopBarSlot(shown) { BellGlyph(readings.unread, focused = false) }
        SystemItem.NETWORK -> TopBarSlot(shown) { NetworkGlyph(readings.network) }
        SystemItem.WEATHER -> TopBarSlot(shown) { readings.weather?.forecast?.current?.let { WeatherReading(it, focused = false) } }
        SystemItem.CLOCK -> Clock(rememberMinuteTick().value, shown.padding(end = clockEndPadding(last)))
        SystemItem.PROFILE -> TopBarSlot(shown) { readings.profile?.let { ProfileAvatar(it) } }
        SystemItem.MUSIC, SystemItem.SYNC -> Unit
    }
}

private fun StatusSettings.canShow(item: SystemItem, readings: SystemReadings): Boolean = when {
    visibility[item] == Visibility.NEVER -> false
    item == SystemItem.MUSIC -> readings.track != null
    item == SystemItem.SYNC -> readings.syncing
    item == SystemItem.WEATHER -> readings.weather?.forecast != null
    item == SystemItem.REMOTE -> readings.remote != null
    item == SystemItem.PROFILE -> readings.profile != null
    item == SystemItem.UPDATE -> readings.updatePending
    else -> true
}

@Composable
private fun Modifier.fade(visible: Boolean): Modifier {
    val opacity by animateFloatAsState(if (visible) 1f else 0f, tween(200))
    return alpha(opacity).then(if (visible) Modifier else Modifier.clearAndSetSemantics {})
}

@Composable
private fun Label(value: String, modifier: Modifier = Modifier) {
    Text(value, color = LocalInk.current.text, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
internal fun RowScope.HomeIndicators() {
    val runtime = LocalStatusRuntime.current ?: return
    val items by runtime.indicators.collectAsState()
    val settings by runtime.settings.collectAsState()
    val music by runtime.music.collectAsState()
    val syncing by runtime.syncing.collectAsState()
    IndicatorRow(settings, items, items.mapTo(mutableSetOf()) { it.id }, Modifier.weight(1f))
    if (settings.visibility[SystemItem.MUSIC] != Visibility.NEVER) {
        music.track?.let { TrackLabel(it) }
    }
    if (syncing && settings.visibility[SystemItem.SYNC] != Visibility.NEVER) SyncSpinner()
}

@Composable
private fun SyncSpinner(modifier: Modifier = Modifier, visible: Boolean = true) {
    val angle = if (!visible || LocalLowEffects.current) null else rememberInfiniteTransition(label = "sync").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "sync rotation",
    )
    val ink = LocalInk.current.text
    TopBarSlot(modifier) {
        Canvas(Modifier.size(13.dp).progressSemantics().semantics { contentDescription = "Syncing changes" }) {
            val stroke = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round)
            drawArc(ink, angle?.value ?: -90f, 270f, false, style = stroke)
        }
    }
}

@Composable
private fun TrackLabel(track: String, modifier: Modifier = Modifier) {
    val bars = Color(0xFF6BD3FF).onPage()
    Row(
        modifier.widthIn(max = 232.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(Modifier.size(13.dp)) {
            for ((index, height) in listOf(.36f, .86f, .58f, .28f).withIndex()) {
                val x = (index + .5f) * size.width / 4f
                val half = size.height * height / 2f
                drawLine(bars, Offset(x, center.y - half), Offset(x, center.y + half),
                    strokeWidth = 1.7.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        Label(track)
    }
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
                        Image(vector, item.title, Modifier.size(minOf(slot, 16.dp)), colorFilter = ColorFilter.tint(Color(item.color).onPage()))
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
