package com.garulf.overwatch.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.ui.ART_CORNER
import com.garulf.overwatch.ui.theme.LocalAccent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.garulf.overwatch.ui.FOCUS_OUTLINE_COLOR
import com.garulf.overwatch.ui.FOCUS_OUTLINE_WIDTH
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SnapEasing
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.weather.weatherKind
import java.time.Instant
import kotlin.math.roundToInt

val TOP_BAR_HEIGHT = 29.dp
private const val ITEM_FOCUS_MS = 120
private const val ITEM_FOCUSED_SCALE = 1.06f
private val itemShape = RoundedCornerShape(3.dp)
private val AVATAR_SIZE = 25.dp
private val AVATAR_FRAME = 2.dp
private val frameShape = RoundedCornerShape(ART_CORNER + AVATAR_FRAME)

@Composable
fun TopBar(
    weather: WeatherState,
    network: NetworkKind,
    now: Instant,
    searchFocus: FocusRequester,
    notificationsFocus: FocusRequester,
    weatherFocus: FocusRequester,
    downFocus: FocusRequester,
    onOpenMenu: () -> Unit,
    onSearch: () -> Unit,
    onNotifications: () -> Unit,
    onWeather: () -> Unit,
    profile: Profile?,
    onProfiles: () -> Unit,
    modifier: Modifier = Modifier,
    profileFocus: FocusRequester = remember { FocusRequester() },
    focusable: Boolean = true,
) {
    val down = Modifier.focusProperties {
        this.down = downFocus
        canFocus = focusable
    }
    Row(
        modifier = modifier.fillMaxWidth().height(TOP_BAR_HEIGHT).padding(end = 12.dp).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val search = down
            .focusProperties { left = FocusRequester.Cancel }
            .focusRequester(searchFocus)
            .onPreviewKeyEvent { event ->
                val opensMenu = event.key == Key.DirectionLeft
                if (opensMenu && event.type == KeyEventType.KeyDown) onOpenMenu()
                opensMenu
            }
        TopBarItem(onClick = onSearch, modifier = search) { Glyph(searchIcon, "Search") }
        TopBarItem(onClick = onNotifications, modifier = down.focusRequester(notificationsFocus)) {
            Glyph(bellIcon, "Notifications")
        }
        Box(Modifier.widthIn(min = 26.dp), contentAlignment = Alignment.Center) { Glyph(networkIcon(network)) }
        WeatherItem(weather, onWeather, down.focusRequester(weatherFocus))
        Clock(now, Modifier.padding(start = 5.dp, end = 11.dp))
        if (profile != null) Avatar(profile, onProfiles, down.focusRequester(profileFocus))
    }
}

@Composable
private fun WeatherItem(weather: WeatherState, onClick: () -> Unit, modifier: Modifier) {
    val forecast = weather.forecast
    when {
        !weather.loaded -> Unit
        weather.location == null -> TopBarItem(onClick = onClick, modifier = modifier) {
            Text("Set location", color = OverwatchColors.Text, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
        forecast != null -> TopBarItem(onClick = onClick, modifier = modifier) {
            WeatherGlyph(weatherKind(forecast.current.code), forecast.current.isDay, Modifier.size(18.dp))
            Text(
                text = "${forecast.current.temperature.roundToInt()}°",
                color = OverwatchColors.Text,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun Avatar(profile: Profile, onClick: () -> Unit, modifier: Modifier) {
    val accent = LocalAccent.current
    FocusableSurface(
        onClick = onClick,
        shape = frameShape,
        modifier = modifier.size(AVATAR_SIZE).semantics { contentDescription = "Profile: ${profile.name}" },
    ) { focused ->
        Box(
            Modifier.size(AVATAR_SIZE).background(if (focused) Color.White else accent, frameShape),
            contentAlignment = Alignment.Center,
        ) {
            AvatarTile(profile, AVATAR_SIZE - AVATAR_FRAME * 2)
        }
    }
}

@Composable
private fun TopBarItem(onClick: () -> Unit, modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    FocusableSurface(onClick = onClick, shape = itemShape, modifier = modifier) { focused ->
        Row(
            modifier = Modifier
                .height(23.dp)
                .widthIn(min = 26.dp)
                .background(if (focused) Color.White.copy(alpha = 0.12f) else Color.Transparent, itemShape)
                .padding(horizontal = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable
private fun FocusableSurface(
    onClick: () -> Unit,
    shape: Shape,
    modifier: Modifier,
    content: @Composable (focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) ITEM_FOCUSED_SCALE else 1f,
        animationSpec = tween(ITEM_FOCUS_MS, easing = SnapEasing),
        label = "topBarScale",
    )
    Box(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .focusBorder(focused, shape)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        content(focused)
    }
}

private fun Modifier.focusBorder(focused: Boolean, shape: Shape): Modifier =
    if (focused) border(FOCUS_OUTLINE_WIDTH, FOCUS_OUTLINE_COLOR, shape) else this

@Composable
private fun Glyph(vector: ImageVector, description: String? = null) {
    Image(imageVector = vector, contentDescription = description, modifier = Modifier.size(15.dp))
}

private fun icon24(build: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply(build)
        .build()

internal val searchIcon = icon24 {
    stroke(circle(10.5f, 10.5f, 6.5f) + "M20 20l-4.6-4.6", Color.White, width = 2.2f)
}

internal val bellIcon = icon24 {
    fill(
        "M12 2.2a1.6 1.6 0 0 1 1.6 1.6v.6A6.5 6.5 0 0 1 18.5 10.8V16l2 2.3V19.5h-17v-1.2l2-2.3v-5.2" +
            "a6.5 6.5 0 0 1 4.9-6.4v-.6A1.6 1.6 0 0 1 12 2.2zM9.6 20.8h4.8a2.4 2.4 0 0 1-4.8 0z",
        Color.White,
    )
}

private const val WIFI_ARCS = "M2.5 9a14 14 0 0 1 19 0M5.8 12.4a9.3 9.3 0 0 1 12.4 0M9.1 15.8a4.6 4.6 0 0 1 5.8 0"

private val wifiIcon = icon24 {
    stroke(WIFI_ARCS, Color.White, width = 2.2f)
    fill(circle(12f, 19.3f, 1.5f), Color.White)
}

private val ethernetIcon = icon24 {
    stroke("M4 8h3V5h10v3h3v11H4z", Color.White, width = 2f)
    stroke("M9 13v3M12 13v3M15 13v3", Color.White, width = 2f)
}

private val offlineIcon = icon24 {
    stroke(WIFI_ARCS, OverwatchColors.Muted, width = 2.2f)
    fill(circle(12f, 19.3f, 1.5f), OverwatchColors.Muted)
    stroke("M4 3l16 18", Color.White, width = 2.2f)
}

private fun networkIcon(kind: NetworkKind): ImageVector = when (kind) {
    NetworkKind.WIFI -> wifiIcon
    NetworkKind.ETHERNET -> ethernetIcon
    NetworkKind.NONE -> offlineIcon
}
