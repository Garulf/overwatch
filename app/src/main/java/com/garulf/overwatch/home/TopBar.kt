package com.garulf.overwatch.home

import com.garulf.overwatch.status.HomeIndicators
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.weather.CurrentWeather
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.weather.weatherKind
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import com.garulf.overwatch.update.ui.UPDATE_AVAILABLE
import com.garulf.overwatch.update.ui.UpdateBadgeIcon

val TOP_BAR_HEIGHT = 30.dp
const val TOP_BAR_TAG = "top-bar"
const val BELL_BADGE_TAG = "bell-badge"
private const val BADGE_MAX = 9
private val BADGE_PADDING = 6.dp
private val ITEM_PADDING = 7.5.dp
internal val OVERSCAN_END_INSET = 12.dp
private val GLYPH_SIZE = 18.dp
private val BELL_SIZE = 13.5.dp
private val NETWORK_SIZE = 13.5.dp
private val UPDATE_SIZE = 15.dp
private val AVATAR_SIZE = 24.dp
private const val BACKDROP_MS = 200
private val BackdropColor = Color.Black.copy(alpha = 0.5f)
private val FocusedContent = Color.Black
private val focusedTint = ColorFilter.tint(FocusedContent)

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
    badgeCount: Int = 0,
    remote: RemoteStatus? = null,
    remoteFocus: FocusRequester = remember { FocusRequester() },
    onRemote: () -> Unit = {},
    updatePending: Boolean = false,
    onUpdate: () -> Unit = {},
) {
    val down = Modifier.focusProperties {
        this.down = downFocus
        canFocus = focusable
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TOP_BAR_HEIGHT)
            .backdropWhileFocused()
            .padding(end = OVERSCAN_END_INSET)
            .testTag(TOP_BAR_TAG)
            .focusGroup(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HomeIndicators()
        val search = down
            .focusProperties { left = FocusRequester.Cancel }
            .focusRequester(searchFocus)
            .onPreviewKeyEvent { event ->
                val opensMenu = event.key == Key.DirectionLeft
                if (opensMenu && event.type == KeyEventType.KeyDown) onOpenMenu()
                opensMenu
            }
        TopBarItem(onClick = onSearch, modifier = search) { focused -> SearchGlyph(focused) }
        if (remote != null) {
            TopBarItem(onClick = onRemote, modifier = down.focusRequester(remoteFocus)) { focused ->
                RemoteIndicator(remote, focused)
            }
        }
        if (updatePending) TopBarItem(onClick = onUpdate, modifier = down) { focused -> UpdateGlyph(focused) }
        TopBarItem(onClick = onNotifications, modifier = down.focusRequester(notificationsFocus)) { focused ->
            BellGlyph(badgeCount, focused)
        }
        TopBarSlot { NetworkGlyph(network) }
        WeatherItem(weather, onWeather, down.focusRequester(weatherFocus))
        Clock(now, Modifier.padding(end = clockEndPadding(last = profile == null)))
        if (profile != null) Avatar(profile, onProfiles, down.focusRequester(profileFocus))
    }
}

internal fun clockEndPadding(last: Boolean): Dp = if (last) ITEM_PADDING else 0.dp

@Composable
internal fun SearchGlyph(focused: Boolean) {
    Glyph(searchIcon, focused, "Search")
}

@Composable
internal fun BellGlyph(count: Int, focused: Boolean) {
    Box {
        Glyph(bellIcon, focused, bellDescription(count), BELL_SIZE)
        if (count > 0) NoticeBadge(count, Modifier.align(Alignment.TopEnd))
    }
}

@Composable
internal fun UpdateGlyph(focused: Boolean) {
    UpdateBadgeIcon(contentColor(focused), Modifier.size(UPDATE_SIZE), UPDATE_AVAILABLE)
}

@Composable
internal fun NetworkGlyph(kind: NetworkKind) {
    Glyph(networkIcon(kind), focused = false, size = NETWORK_SIZE)
}

@Composable
internal fun RowScope.WeatherReading(current: CurrentWeather, focused: Boolean) {
    WeatherGlyph(
        weatherKind(current.code),
        current.isDay,
        Modifier.size(GLYPH_SIZE),
        colorFilter = if (focused) focusedTint else null,
    )
    Text(
        text = "${current.temperature.roundToInt()}°",
        color = contentColor(focused),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
internal fun ProfileAvatar(profile: Profile) {
    AvatarTile(profile, AVATAR_SIZE, shape = RectangleShape)
}

private fun bellDescription(count: Int) = if (count > 0) "Notifications, $count new" else "Notifications"

@Composable
private fun NoticeBadge(count: Int, modifier: Modifier) {
    Text(
        text = if (count > BADGE_MAX) "$BADGE_MAX+" else count.toString(),
        color = Color.White,
        fontSize = 9.sp,
        lineHeight = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .centredOnCorner()
            .testTag(BELL_BADGE_TAG)
            .background(OverwatchColors.Accent, RoundedCornerShape(percent = 50))
            .padding(horizontal = BADGE_PADDING),
    )
}

private fun Modifier.centredOnCorner(): Modifier = layout { measurable, _ ->
    val placeable = measurable.measure(Constraints())
    layout(0, 0) { placeable.place(-placeable.width / 2, -placeable.height / 2) }
}

@Composable
private fun Modifier.backdropWhileFocused(): Modifier {
    val instant = LocalLowEffects.current
    val opacity = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    return onFocusChanged { state ->
        val target = if (state.hasFocus) 1f else 0f
        scope.launch { if (instant) opacity.snapTo(target) else opacity.animateTo(target, tween(BACKDROP_MS)) }
    }.drawBehind { drawRect(BackdropColor, alpha = opacity.value) }
}

@Composable
private fun WeatherItem(weather: WeatherState, onClick: () -> Unit, modifier: Modifier) {
    val forecast = weather.forecast
    when {
        !weather.loaded -> Unit
        weather.location == null -> TopBarItem(onClick = onClick, modifier = modifier) { focused ->
            Text("Set location", color = contentColor(focused), fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
        forecast != null -> TopBarItem(onClick = onClick, modifier = modifier) { focused ->
            WeatherReading(forecast.current, focused)
        }
    }
}

@Composable
private fun Avatar(profile: Profile, onClick: () -> Unit, modifier: Modifier) {
    TopBarItem(
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = "Profile: ${profile.name}" },
    ) {
        ProfileAvatar(profile)
    }
}

private fun contentColor(focused: Boolean): Color = if (focused) FocusedContent else OverwatchColors.Text

@Composable
private fun TopBarItem(onClick: () -> Unit, modifier: Modifier, content: @Composable RowScope.(focused: Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    TopBarSlot(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) Color.White else Color.Transparent)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        content(focused)
    }
}

@Composable
internal fun TopBarSlot(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxHeight().padding(horizontal = ITEM_PADDING),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun Glyph(vector: ImageVector, focused: Boolean, description: String? = null, size: Dp = GLYPH_SIZE) {
    Image(
        imageVector = vector,
        contentDescription = description,
        colorFilter = if (focused) focusedTint else null,
        modifier = Modifier.size(size),
    )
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

internal fun networkIcon(kind: NetworkKind): ImageVector = when (kind) {
    NetworkKind.WIFI -> wifiIcon
    NetworkKind.ETHERNET -> ethernetIcon
    NetworkKind.NONE -> offlineIcon
}
