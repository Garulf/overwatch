package com.garulf.overwatch.next.home

import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.theme.weatherGlyph
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.status.HomeIndicators
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.weather.weatherKind
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal const val NEXT_BAR_TAG = "next-top-bar"

internal fun nextSectionTag(item: MenuItem) = "next-section-${item.name}"

internal const val MORE_TAG = "next-section-more"

private val BAR_TOP = 24.dp
private val BAR_HEIGHT = 48.dp
private val ITEM_HEIGHT = 30.dp
private val MARK_SIZE = 26.dp
private const val SECTIONS_SHOWN = 4
private const val LOW_BATTERY = 20
private const val NOTICES_MAX = 9

/** The sections named in the bar, then the ones behind "More". Home is the mark and Settings has its own icon. */
internal fun barSections(visible: List<MenuItem>): Pair<List<MenuItem>, List<MenuItem>> {
    val (power, sections) = visible.filter { it != MenuItem.HOME && it != MenuItem.SETTINGS }.partition { it == MenuItem.POWER }
    return sections.take(SECTIONS_SHOWN) to sections.drop(SECTIONS_SHOWN) + power
}

/** Remembers the bar's focused item, so focus coming back up lands where it left. */
internal class NextBarFocus {
    private val requesters = HashMap<String, FocusRequester>()
    private var last: String? = null
    private var first: String? = null

    fun requester(name: String): FocusRequester = requesters.getOrPut(name) { FocusRequester() }

    fun begin(name: String) {
        first = name
    }

    fun focused(name: String) {
        last = name
    }

    fun destination(): FocusRequester? = (last ?: first)?.let(requesters::get)

    fun reset() {
        last = null
    }
}

internal data class NextBarState(
    val sections: List<MenuItem>,
    val weather: WeatherState,
    val network: NetworkKind,
    val remote: RemoteStatus?,
    val notices: Int,
    val updatePending: Boolean,
    val profile: Profile?,
    val now: Instant,
    val moreOpen: Boolean,
)

internal class NextBarActions(
    val choose: (MenuItem) -> Unit,
    val night: ((MenuItem) -> Unit)?,
    val more: () -> Unit,
    val weather: () -> Unit,
    val remote: () -> Unit,
    val update: () -> Unit,
    val search: () -> Unit,
    val notifications: () -> Unit,
    val profiles: () -> Unit,
)

@Composable
internal fun NextTopBar(
    state: NextBarState,
    compact: Boolean,
    enabled: Boolean,
    focus: NextBarFocus,
    below: () -> FocusRequester?,
    actions: NextBarActions,
    onMorePlaced: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalNextTokens.current
    val compactAmount by animateFloatAsState(if (compact) 1f else 0f, NextMotion.handoff(LocalLowEffects.current), label = "nextBar")
    val full = Modifier.graphicsLayer { alpha = 1f - compactAmount }
    var iconsWidth by remember { mutableIntStateOf(0) }
    val scope = BarScope(focus, enabled, below)
    Row(
        modifier.padding(horizontal = SAFE_X).offset(y = BAR_TOP).fillMaxWidth().height(BAR_HEIGHT).testTag(NEXT_BAR_TAG).focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mark()
        Box(Modifier.padding(start = 12.dp), contentAlignment = Alignment.CenterStart) {
            BasicText("Overwatch", style = NextType.wordmark.copy(color = tokens.screen), modifier = full)
            BasicText(
                "Home",
                style = NextType.item.copy(color = tokens.screen),
                modifier = Modifier.graphicsLayer { alpha = compactAmount },
            )
        }
        Row(full.padding(start = 14.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            state.sections.forEachIndexed { index, item ->
                scope.Item(
                    name = item.name,
                    onClick = { actions.choose(item) },
                    onHold = actions.night?.takeIf { item == MenuItem.MOVIES || item == MenuItem.GAMES }?.let { night -> { night(item) } },
                    first = index == 0,
                    modifier = Modifier.testTag(nextSectionTag(item)),
                ) { ink -> BarLabel(item.nextLabel, ink) }
            }
            scope.Item(
                name = "more",
                onClick = actions.more,
                held = state.moreOpen,
                first = state.sections.isEmpty(),
                modifier = Modifier.testTag(MORE_TAG).onGloballyPositioned { onMorePlaced(it.positionInRoot().x) },
            ) { ink -> BarLabel("More", ink) }
        }
        Row(Modifier.weight(1f).padding(horizontal = 12.dp), Arrangement.End, Alignment.CenterVertically) { HomeIndicators() }
        Box(Modifier.graphicsLayer { translationX = iconsWidth * compactAmount }) { WeatherItem(state.weather, scope, actions.weather) }
        Row(full.onSizeChanged { iconsWidth = it.width }, verticalAlignment = Alignment.CenterVertically) {
            BarIcons(state, scope, actions)
        }
        if (state.profile != null) Avatar(state.profile, scope, actions.profiles)
        BarClock(state.now)
    }
}

internal val MenuItem.nextLabel: String get() = if (this == MenuItem.TV_SHOWS) "TV shows" else label

@Composable
private fun Mark() {
    val accent = LocalAccent.current
    Spacer(
        Modifier.size(MARK_SIZE).drawBehind {
            val stroke = size.minDimension * 0.17f
            drawCircle(accent, radius = (size.minDimension - stroke) / 2, style = Stroke(stroke))
        },
    )
}

@Composable
private fun BarIcons(state: NextBarState, scope: BarScope, actions: NextBarActions) {
    if (state.network == NetworkKind.NONE) {
        NextIcon(NextGlyph.WARNING, LocalNextTokens.current.dim, Modifier.padding(horizontal = 9.dp), description = "Offline")
    }
    val battery = state.remote?.batteryPercent?.takeIf { it <= LOW_BATTERY }
    if (battery != null) {
        scope.Item("remote", actions.remote) { ink -> BarLabel("Remote $battery%", ink) }
    }
    if (state.updatePending) {
        scope.Item("update", actions.update, compact = true) { ink -> NextIcon(NextGlyph.UPDATE, ink, description = "Update available") }
    }
    scope.Item("search", actions.search, compact = true) { ink -> NextIcon(NextGlyph.SEARCH, ink, description = "Search") }
    scope.Item("notifications", actions.notifications, compact = true) { ink -> Bell(state.notices, ink) }
    scope.Item("settings", { actions.choose(MenuItem.SETTINGS) }, compact = true) { ink ->
        NextIcon(NextGlyph.SETTINGS, ink, description = MenuItem.SETTINGS.label)
    }
}

@Composable
private fun Bell(notices: Int, ink: Color) {
    Box(contentAlignment = Alignment.Center) {
        NextIcon(NextGlyph.BELL, ink, description = if (notices > 0) "Notifications, $notices new" else "Notifications")
        if (notices > 0) {
            val tokens = LocalNextTokens.current
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 6.dp, y = (-5).dp)
                    .background(LocalAccent.current, CircleShape)
                    .widthIn(min = 11.dp)
                    .padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(if (notices > NOTICES_MAX) "$NOTICES_MAX+" else "$notices", style = NextType.badge.copy(color = tokens.room))
            }
        }
    }
}

@Composable
private fun WeatherItem(weather: WeatherState, scope: BarScope, onClick: () -> Unit) {
    if (!weather.loaded) return
    val current = weather.forecast?.current
    when {
        weather.location == null -> scope.Item("weather", onClick) { ink -> BarLabel("Set location", ink) }
        current != null -> scope.Item("weather", onClick) { ink ->
            NextIcon(weatherGlyph(weatherKind(current.code), current.isDay), ink)
            Spacer(Modifier.size(12.dp))
            BarLabel("${current.temperature.roundToInt()}°${weather.unit.letter}", ink)
        }
    }
}

private val TemperatureUnit.letter get() = if (this == TemperatureUnit.CELSIUS) "C" else "F"

@Composable
private fun Avatar(profile: Profile, scope: BarScope, onClick: () -> Unit) {
    val accent = LocalAccent.current
    scope.Slot("profile", onClick, Modifier.padding(start = 6.dp).semantics { contentDescription = "Profile: ${profile.name}" }) { focused ->
        val ring = if (focused) Modifier.border(2.dp, accent, CircleShape) else Modifier
        Box(ring.size(30.dp), contentAlignment = Alignment.Center) { AvatarTile(profile, 24.dp, shape = CircleShape) }
    }
}

@Composable
private fun BarClock(now: Instant) {
    val pattern = if (DateFormat.is24HourFormat(LocalContext.current)) "HH:mm" else "h:mm a"
    val formatter = remember(pattern) { DateTimeFormatter.ofPattern(pattern, Locale.getDefault()) }
    BasicText(
        now.atZone(ZoneId.systemDefault()).format(formatter),
        style = NextType.clock.copy(color = LocalNextTokens.current.screen),
        maxLines = 1,
        modifier = Modifier.padding(start = 13.dp),
    )
}

@Composable
private fun BarLabel(text: String, ink: Color) {
    BasicText(text, style = NextType.action.copy(color = ink), maxLines = 1)
}

private class BarScope(val focus: NextBarFocus, val enabled: Boolean, val below: () -> FocusRequester?) {
    /** A label or icon that turns into a filled pill while it has focus. */
    @Composable
    fun Item(
        name: String,
        onClick: () -> Unit,
        onHold: (() -> Unit)? = null,
        first: Boolean = false,
        compact: Boolean = false,
        held: Boolean = false,
        modifier: Modifier = Modifier,
        content: @Composable RowScope.(ink: Color) -> Unit,
    ) {
        val tokens = LocalNextTokens.current
        Slot(name, onClick, modifier, onHold, first) { focused ->
            val lit = focused || held
            val motion = NextMotion.focus<Color>(LocalLowEffects.current)
            val accent = LocalAccent.current
            val fill by animateColorAsState(if (lit) accent else accent.copy(alpha = 0f), motion, label = "barFill")
            val ink by animateColorAsState(if (lit) tokens.room else tokens.dim, motion, label = "barInk")
            Row(
                Modifier.background(fill, CircleShape).height(ITEM_HEIGHT).padding(horizontal = if (compact) 9.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { content(ink) }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun Slot(
        name: String,
        onClick: () -> Unit,
        modifier: Modifier = Modifier,
        onHold: (() -> Unit)? = null,
        first: Boolean = false,
        content: @Composable (focused: Boolean) -> Unit,
    ) {
        var focused by remember { mutableStateOf(false) }
        if (first) focus.begin(name)
        Box(
            modifier
                .focusRequester(focus.requester(name))
                .focusProperties {
                    canFocus = enabled
                    up = FocusRequester.Cancel
                    down = below() ?: FocusRequester.Cancel
                    if (first) left = FocusRequester.Cancel
                }
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) focus.focused(name)
                }
                .combinedClickable(interactionSource = null, indication = null, onClick = onClick, onLongClick = onHold),
        ) { content(focused) }
    }
}
