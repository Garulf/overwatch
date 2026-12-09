package com.garulf.overwatch.quick

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.home.WeatherGlyph
import com.garulf.overwatch.home.bellIcon
import com.garulf.overwatch.home.circle
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.home.stroke
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SnapEasing
import com.garulf.overwatch.weather.WeatherKind
import com.garulf.overwatch.weather.WeatherState

private const val SLIDE_MS = 220
private val PanelWidth = 310.dp
private val RailWidth = 46.dp
private val TabSize = 32.dp
private val TabFocused = Color(0xFFE8ECEF)
private val TabFocusedIcon = Color(0xFF13202C)
private val TabSelected = Color(0xFF24303C)

@Composable
fun QuickAccessPanel(
    initialTab: QuickTab,
    weather: WeatherState,
    lowEffects: Boolean,
    onLowEffects: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    now: () -> Long = System::currentTimeMillis,
) {
    val context = LocalContext.current
    var tab by remember(initialTab) { mutableStateOf(initialTab) }
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val tabRequesters = remember { QuickTab.entries.associateWith { FocusRequester() } }
    val bodyRequester = remember { FocusRequester() }

    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visibleState = visible, enter = fadeIn(tween(SLIDE_MS, easing = SnapEasing))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        }
        AnimatedVisibility(
            visibleState = visible,
            enter = slideInHorizontally(tween(SLIDE_MS, easing = SnapEasing)) { it },
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            Box(Modifier.width(PanelWidth).fillMaxHeight().background(OverwatchColors.QuickAccessPanel)) {
                TabRail(
                    selected = tab,
                    onSelect = { tab = it },
                    requesters = tabRequesters,
                    bodyRequester = bodyRequester,
                    modifier = Modifier.align(Alignment.TopEnd),
                )
                TabBody(
                    tab = tab,
                    weather = weather,
                    lowEffects = lowEffects,
                    onLowEffects = onLowEffects,
                    onOpenSettings = onOpenSettings,
                    onLaunch = { intent: Intent -> context.launchSettings(intent) },
                    now = now,
                    modifier = Modifier.align(Alignment.TopStart).focusRequester(bodyRequester),
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TabRail(
    selected: QuickTab,
    onSelect: (QuickTab) -> Unit,
    requesters: Map<QuickTab, FocusRequester>,
    bodyRequester: FocusRequester,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .width(RailWidth)
            .fillMaxHeight()
            .background(OverwatchColors.Rail)
            .padding(top = 14.dp)
            .focusProperties { enter = { requesters.getValue(selected) } }
            .focusGroup(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        QuickTab.entries.forEach { entry ->
            RailTab(
                tab = entry,
                selected = entry == selected,
                onFocused = { onSelect(entry) },
                modifier = Modifier
                    .focusRequester(requesters.getValue(entry))
                    .focusProperties {
                        left = bodyRequester
                        right = bodyRequester
                    },
            )
        }
    }
}

@Composable
private fun RailTab(tab: QuickTab, selected: Boolean, onFocused: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = modifier
            .size(TabSize)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .background(
                when {
                    focused -> TabFocused
                    selected -> TabSelected
                    else -> Color.Transparent
                },
                shape,
            )
            .border(1.dp, if (focused) Color.White else Color.Transparent, shape)
            .semantics { contentDescription = tab.title() }
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        val tint = when {
            focused -> TabFocusedIcon
            selected -> Color.White
            else -> OverwatchColors.Muted
        }
        TabIcon(tab, tint)
    }
}

@Composable
private fun TabIcon(tab: QuickTab, tint: Color) {
    when (tab) {
        QuickTab.WEATHER -> WeatherGlyph(WeatherKind.PARTLY_CLOUDY, isDay = true, Modifier.size(18.dp))
        QuickTab.NOTIFICATIONS -> TintedIcon(bellIcon, tint)
        QuickTab.QUICK_SETTINGS -> TintedIcon(slidersIcon, tint)
    }
}

@Composable
private fun TintedIcon(vector: ImageVector, tint: Color) {
    Image(vector, contentDescription = null, modifier = Modifier.size(15.dp), colorFilter = ColorFilter.tint(tint))
}

private val slidersIcon: ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply {
            stroke("M4 7h16M4 12h16M4 17h16", Color.White, width = 2f)
            fill(circle(9f, 7f, 2.6f), Color.White)
            fill(circle(15f, 12f, 2.6f), Color.White)
            fill(circle(8f, 17f, 2.6f), Color.White)
        }
        .build()

@Composable
private fun TabBody(
    tab: QuickTab,
    weather: WeatherState,
    lowEffects: Boolean,
    onLowEffects: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onLaunch: (Intent) -> Unit,
    now: () -> Long,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .width(PanelWidth - RailWidth)
            .fillMaxHeight()
            .padding(start = 13.dp, end = 13.dp, top = 16.dp)
            .focusGroup(),
    ) {
        Text(tab.title(), color = OverwatchColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(
            tab.subtitle(weather).uppercase(),
            color = OverwatchColors.Muted,
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
            modifier = Modifier.padding(top = 3.dp, bottom = 9.dp),
        )
        when (tab) {
            QuickTab.NOTIFICATIONS -> NotificationsTab()
            QuickTab.QUICK_SETTINGS -> QuickSettingsTab(lowEffects, onLowEffects, onLaunch)
            QuickTab.WEATHER -> WeatherTab(weather, now(), onOpenSettings)
        }
    }
}

internal fun QuickTab.title() = when (this) {
    QuickTab.NOTIFICATIONS -> "Notifications"
    QuickTab.QUICK_SETTINGS -> "Quick settings"
    QuickTab.WEATHER -> "Weather"
}

private fun QuickTab.subtitle(weather: WeatherState) = when (this) {
    QuickTab.NOTIFICATIONS -> "All caught up"
    QuickTab.QUICK_SETTINGS -> "This device"
    QuickTab.WEATHER -> weather.location?.name ?: "No location"
}
