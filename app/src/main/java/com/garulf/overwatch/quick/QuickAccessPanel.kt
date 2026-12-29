package com.garulf.overwatch.quick

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ha.HaSession
import com.garulf.overwatch.home.WeatherGlyph
import com.garulf.overwatch.home.bellIcon
import com.garulf.overwatch.home.circle
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.home.stroke
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.ui.InInterfaceStyle
import com.garulf.overwatch.notify.Notice
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.ui.footer.footerInset
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.footer.MENU_TOP_INSET
import com.garulf.overwatch.ui.focusFlash
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SteamFocusEasing
import com.garulf.overwatch.weather.WeatherKind
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.UiSound
import kotlinx.coroutines.delay

val QUICK_PANEL_WIDTH = 261.dp
const val QUICK_PANEL_TAG = "quick-panel"
private val NextPanelWidth = 300.dp
private val NextPanelMargin = 24.dp
private val NextPanelShape = RoundedCornerShape(14.dp)
private val TabDisc = 32.dp
private val RailWidth = 36.dp
private val NextRailWidth = 48.dp
private val TabHeight = 48.dp
private val TabIconSize = 18.dp
private val RailLine = 0.75.dp
private val RailLineColor = Color.White.copy(alpha = 0.1f)
private val TabFlash = Color.White.copy(alpha = 0.3f)
private val TabSettle = Color.White.copy(alpha = 0.1f)
private const val TAB_ICON_SCALE = 1.1f
private const val ICON_SCALE_MS = 320

private const val SLIDE_MS = 250
private const val NOTICE_TICK_MS = 30_000L
private val SlideEasing = CubicBezierEasing(0.37f, 0f, 0.63f, 1f)
private const val SWITCH_IN_MS = 320
private const val SWITCH_IN_DELAY_MS = 80
private const val SWITCH_OUT_MS = 80
private const val SWITCH_IN_SHIFT = 0.12f
private const val SWITCH_OUT_SHIFT = 0.08f
private val SwitchInEasing = CubicBezierEasing(0f, 0f, 0.1f, 1f)
private val SwitchOutEasing = CubicBezierEasing(0.6f, 0f, 1f, 1f)

@Composable
internal fun QuickAccessPanel(
    initialTab: QuickTab,
    weather: WeatherState,
    lowEffects: Boolean,
    onLowEffects: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onLaunchSettings: (Intent) -> Unit,
    now: () -> Long = System::currentTimeMillis,
    notices: List<Notice> = emptyList(),
    onNotificationsOpened: () -> Unit = {},
    onOpenNotice: (Notice) -> Unit = {},
    system: QuickSystemState = QuickSystemState(),
    systemActions: QuickSystemActions = QuickSystemActions(),
    focusConnections: Boolean = false,
    bottomInset: Dp = footerInset(),
    homeAssistant: HaSession? = null,
    pins: QuickPins = QuickPins(),
) {
    var tab by remember(initialTab) { mutableStateOf(initialTab) }
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val tabRequesters = remember { QuickTab.entries.associateWith { FocusRequester() } }
    val bodyRequester = remember { FocusRequester() }
    val connectionsRequester = remember { FocusRequester() }
    var enterConnections by remember(initialTab) {
        mutableStateOf(focusConnections && pins.order.isEmpty() && initialTab == QuickTab.QUICK_SETTINGS)
    }

    LaunchedEffect(tab, homeAssistant) {
        if (tab == QuickTab.HOME_ASSISTANT && homeAssistant == null) {
            tab = QuickTab.QUICK_SETTINGS
            tabRequesters.getValue(tab).requestFocusIfAttached()
        }
    }
    PanelFrame(visible, bottomInset) { surface ->
        Row(
            surface
                .testTag(QUICK_PANEL_TAG)
                .focusProperties {
                    onEnter = {
                        val target = if (enterConnections) connectionsRequester else bodyRequester
                        enterConnections = false
                        if (!target.requestFocus()) tabRequesters.getValue(tab).requestFocus()
                    }
                }
                .focusGroup(),
        ) {
            TabRail(
                selected = tab,
                showHomeAssistant = homeAssistant != null,
                onSelect = { tab = it },
                requesters = tabRequesters,
                bodyRequester = bodyRequester,
            )
            TabBody(
                tab = tab,
                homeAssistant = homeAssistant,
                pins = pins,
                onExitToRail = { tabRequesters.getValue(tab).requestFocusIfAttached() },
                weather = weather,
                lowEffects = lowEffects,
                onLowEffects = onLowEffects,
                onOpenSettings = onOpenSettings,
                onLaunch = onLaunchSettings,
                system = system,
                systemActions = systemActions,
                connectionsRequester = connectionsRequester,
                now = now,
                notifications = NotificationsBody(
                    notices = notices,
                    onOpened = onNotificationsOpened,
                    onOpen = onOpenNotice,
                    onEmptied = { tabRequesters.getValue(QuickTab.NOTIFICATIONS).requestFocusIfAttached() },
                ),
                modifier = Modifier.focusRequester(bodyRequester),
            )
        }
    }
}

@Composable
private fun PanelFrame(visible: MutableTransitionState<Boolean>, bottomInset: Dp, panel: @Composable (surface: Modifier) -> Unit) {
    val next = interfaceStyle() == InterfaceStyle.NEXT
    val outside = if (next) PaddingValues(top = NextPanelMargin, end = NextPanelMargin, bottom = NextPanelMargin)
    else PaddingValues(top = MENU_TOP_INSET, bottom = bottomInset)
    val size = Modifier.width(quickPanelWidth()).fillMaxHeight()
    InInterfaceStyle {
        Box(Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visibleState = visible,
                enter = slideInHorizontally(tween(SLIDE_MS, easing = SlideEasing)) { it },
                modifier = Modifier.align(Alignment.CenterEnd).padding(outside),
            ) {
                panel(if (next) size.background(LocalNextTokens.current.seat, NextPanelShape) else size.background(OverwatchColors.Deep))
            }
        }
    }
}

@Composable
private fun quickPanelWidth(): Dp = if (interfaceStyle() == InterfaceStyle.NEXT) NextPanelWidth else QUICK_PANEL_WIDTH

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun TabRail(
    selected: QuickTab,
    showHomeAssistant: Boolean,
    onSelect: (QuickTab) -> Unit,
    requesters: Map<QuickTab, FocusRequester>,
    bodyRequester: FocusRequester,
) {
    val sounds = LocalUiSounds.current
    val next = interfaceStyle() == InterfaceStyle.NEXT
    Column(
        modifier = Modifier
            .width(railWidth())
            .fillMaxHeight()
            .drawBehind {
                if (next) return@drawBehind
                val line = RailLine.toPx()
                drawRect(RailLineColor, topLeft = Offset(size.width - line, 0f), size = Size(line, size.height))
            }
            .focusProperties { enter = { requesters.getValue(selected) } }
            .focusGroup(),
        verticalArrangement = Arrangement.Center,
    ) {
        QuickTab.entries.forEach { entry ->
            if (entry == QuickTab.HOME_ASSISTANT && !showHomeAssistant) return@forEach
            RailTab(
                tab = entry,
                selected = entry == selected,
                onEnter = { bodyRequester.requestFocusIfAttached() },
                onFocused = {
                    if (entry != selected) sounds.play(UiSound.CHANGE_TABS)
                    onSelect(entry)
                },
                modifier = Modifier
                    .focusRequester(requesters.getValue(entry))
                    .focusProperties {
                        left = FocusRequester.Cancel
                        right = bodyRequester
                    },
            )
        }
    }
}

@Composable
private fun RailTab(tab: QuickTab, selected: Boolean, onFocused: () -> Unit, onEnter: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val next = interfaceStyle() == InterfaceStyle.NEXT
    val iconScale by animateFloatAsState(
        targetValue = if (focused) TAB_ICON_SCALE else 1f,
        animationSpec = tween(ICON_SCALE_MS, easing = SteamFocusEasing),
        label = "quickTabIcon",
    )
    Box(
        modifier = modifier
            .size(railWidth(), TabHeight)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .then(
                if (next) Modifier else Modifier.focusFlash(
                    focused = focused,
                    flash = TabFlash,
                    settle = TabSettle,
                    idle = if (selected) Color.White.copy(alpha = 0.2f) else Color.Transparent,
                ),
            )
            .semantics { contentDescription = tab.title() }
            .clickable(interactionSource = null, indication = null, onClick = onEnter),
        contentAlignment = Alignment.Center,
    ) {
        if (next) NextTabDisc(tab, focused, selected) else Box(
            Modifier.graphicsLayer {
                scaleX = iconScale
                scaleY = iconScale
            },
        ) {
            TabIcon(tab, if (focused) Color.White else OverwatchColors.MenuIcon)
        }
    }
}

@Composable
private fun railWidth(): Dp = if (interfaceStyle() == InterfaceStyle.NEXT) NextRailWidth else RailWidth

@Composable
private fun NextTabDisc(tab: QuickTab, focused: Boolean, selected: Boolean) {
    val tokens = LocalNextTokens.current
    val fill = when {
        focused -> LocalAccent.current
        selected -> tokens.line
        else -> Color.Transparent
    }
    val ink = when {
        focused -> tokens.room
        selected -> tokens.screen
        else -> tokens.dim
    }
    Box(Modifier.size(TabDisc).background(fill, CircleShape), contentAlignment = Alignment.Center) {
        NextIcon(tab.glyph, ink)
    }
}

private val QuickTab.glyph: NextGlyph
    get() = when (this) {
        QuickTab.NOTIFICATIONS -> NextGlyph.BELL
        QuickTab.QUICK_SETTINGS -> NextGlyph.SLIDERS
        QuickTab.WEATHER -> NextGlyph.CLOUD_SUN
        QuickTab.HOME_ASSISTANT -> NextGlyph.HOUSE
    }

@Composable
private fun TabIcon(tab: QuickTab, tint: Color) {
    when (tab) {
        QuickTab.WEATHER -> WeatherGlyph(WeatherKind.PARTLY_CLOUDY, isDay = true, Modifier.size(TabIconSize))
        QuickTab.NOTIFICATIONS -> TintedIcon(bellIcon, tint)
        QuickTab.QUICK_SETTINGS -> TintedIcon(slidersIcon, tint)
        QuickTab.HOME_ASSISTANT -> TintedIcon(houseIcon, tint)
    }
}

@Composable
private fun TintedIcon(vector: ImageVector, tint: Color) {
    Image(vector, contentDescription = null, modifier = Modifier.size(TabIconSize), colorFilter = ColorFilter.tint(tint))
}

private val houseIcon: ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply { stroke("M3 10L12 3L21 10V21H15V14H9V21H3Z", Color.White, width = 2f) }
        .build()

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
    homeAssistant: HaSession?,
    pins: QuickPins,
    onExitToRail: () -> Unit,
    weather: WeatherState,
    lowEffects: Boolean,
    onLowEffects: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onLaunch: (Intent) -> Unit,
    system: QuickSystemState,
    systemActions: QuickSystemActions,
    connectionsRequester: FocusRequester,
    now: () -> Long,
    notifications: NotificationsBody,
    modifier: Modifier,
) {
    val skipMotion = LocalLowEffects.current
    AnimatedContent(
        targetState = tab,
        transitionSpec = { if (skipMotion) EnterTransition.None togetherWith ExitTransition.None else tabSwitch() },
        modifier = Modifier
            .width(quickPanelWidth() - railWidth())
            .fillMaxHeight()
            .padding(top = 10.5.dp),
        label = "quickTab",
    ) { shown ->
        val active = shown == tab
        Column(
            Modifier.fillMaxSize()
                .then(if (active) modifier else Modifier)
                .focusProperties { onEnter = { if (!active) cancelFocusChange() } }
                .focusGroup(),
        ) {
            if (interfaceStyle() == InterfaceStyle.NEXT) BasicText(
                shown.title(),
                style = NextType.row.copy(color = LocalNextTokens.current.screen),
                modifier = Modifier.padding(start = 12.dp, top = 4.5.dp, bottom = 12.dp),
            ) else Text(
                shown.title(),
                color = Color.White,
                fontSize = 16.5.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 12.dp, top = 4.5.dp, bottom = 12.dp),
            )
            when (shown) {
                QuickTab.NOTIFICATIONS -> {
                    val shownAt by rememberTicker(now)
                    val keys = notifications.notices.map { it.key }
                    LaunchedEffect(keys) { notifications.onOpened() }
                    NotificationsTab(notifications.notices, shownAt, notifications.onOpen, onEmptied = notifications.onEmptied)
                }
                QuickTab.QUICK_SETTINGS -> QuickSettingsTab(
                    lowEffects, onLowEffects, onLaunch, system, systemActions, connectionsRequester, pins, homeAssistant,
                )
                QuickTab.WEATHER -> WeatherTab(weather, now(), onOpenSettings)
                QuickTab.HOME_ASSISTANT -> if (homeAssistant != null && tab == shown) {
                    HomeAssistantContent(homeAssistant, onExitToRail)
                }
            }
        }
    }
}

private fun AnimatedContentTransitionScope<QuickTab>.tabSwitch(): ContentTransform {
    val direction = if (targetState.ordinal < initialState.ordinal) -1 else 1
    val enter = fadeIn(tween(SWITCH_IN_MS, SWITCH_IN_DELAY_MS, SwitchInEasing)) +
        slideInVertically(tween(SWITCH_IN_MS, SWITCH_IN_DELAY_MS, SwitchInEasing)) { (direction * SWITCH_IN_SHIFT * it).toInt() }
    val exit = fadeOut(tween(SWITCH_OUT_MS, easing = SwitchOutEasing)) +
        slideOutVertically(tween(SWITCH_OUT_MS, easing = SwitchOutEasing)) { (-direction * SWITCH_OUT_SHIFT * it).toInt() }
    return enter togetherWith exit using null
}

@Composable
private fun rememberTicker(now: () -> Long): State<Long> {
    val currentNow by rememberUpdatedState(now)
    return produceState(now()) {
        while (true) {
            delay(NOTICE_TICK_MS)
            value = currentNow()
        }
    }
}

private class NotificationsBody(
    val notices: List<Notice>,
    val onOpened: () -> Unit,
    val onOpen: (Notice) -> Unit,
    val onEmptied: () -> Unit,
)

internal fun QuickTab.title() = when (this) {
    QuickTab.NOTIFICATIONS -> "Notifications"
    QuickTab.QUICK_SETTINGS -> "Quick settings"
    QuickTab.WEATHER -> "Weather"
    QuickTab.HOME_ASSISTANT -> "Home Assistant"
}
