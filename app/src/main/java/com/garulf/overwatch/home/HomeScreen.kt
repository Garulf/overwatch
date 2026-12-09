package com.garulf.overwatch.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.flow.StateFlow
import com.garulf.overwatch.ui.requestFocusIfAttached

private enum class FocusZone { SHELF, TOP_BAR }

private val SHELF_X = 27.dp
private val HEADING_Y = 37.dp
private val SHELF_Y = 69.dp
private val NOW_LINE_X = 25.dp
private val NOW_LINE_Y = 259.dp
private val SCRIM_PAD_X = 6.dp
private val SCRIM_PAD_Y = 3.dp
private const val NOW_LINE_FADE_MS = 140

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    network: StateFlow<NetworkKind>,
    imageLoader: ImageLoader,
    backdropLoader: BackdropArtLoader,
    overlayOpen: Boolean,
    onShellEvent: (ShellEvent) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val networkKind by network.collectAsStateWithLifecycle()
    val now by rememberMinuteTick()

    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    var zone by rememberSaveable { mutableStateOf(FocusZone.SHELF) }
    var returnToFirst by rememberSaveable { mutableStateOf(false) }
    var homeHasFocus by remember { mutableStateOf(false) }
    var shelfFocusRequests by remember { mutableIntStateOf(0) }
    val capsuleFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val notificationsFocus = remember { FocusRequester() }
    val weatherFocus = remember { FocusRequester() }
    var overlayOpener by remember { mutableStateOf<FocusRequester?>(null) }
    val openFromTopBar = { opener: FocusRequester, event: ShellEvent ->
        overlayOpener = opener
        onShellEvent(event)
    }

    val overlayOpenNow by rememberUpdatedState(overlayOpen)
    val shelf = state.shelf
    val selectedEntry = shelf?.getOrNull(selectedIndex)
    val art by rememberBackdropArt(selectedEntry?.app, backdropLoader, enabled = !state.lowEffects)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onResume()
        if (returnToFirst) {
            returnToFirst = false
            selectedIndex = 0
            zone = FocusZone.SHELF
            shelfFocusRequests++
        }
    }

    var initialFocusDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(shelf == null) {
        if (shelf == null || overlayOpenNow) return@LaunchedEffect
        if (!initialFocusDone) {
            initialFocusDone = true
            shelfFocusRequests++
        }
    }

    LaunchedEffect(shelf?.size) {
        val size = shelf?.size ?: return@LaunchedEffect
        val lastIndex = (size - 1).coerceAtLeast(0)
        val clamped = selectedIndex > lastIndex
        if (clamped) selectedIndex = lastIndex
        val lostFocus = clamped || size == 0
        if (lostFocus && zone == FocusZone.SHELF && !homeHasFocus && !overlayOpenNow) shelfFocusRequests++
    }

    LaunchedEffect(overlayOpen) {
        val opener = overlayOpener
        if (overlayOpen || opener == null) return@LaunchedEffect
        withFrameNanos {}
        opener.requestFocusIfAttached()
        overlayOpener = null
    }

    LaunchedEffect(shelfFocusRequests) {
        if (shelfFocusRequests == 0) return@LaunchedEffect
        withFrameNanos {}
        if (!overlayOpenNow && !capsuleFocus.requestFocusIfAttached()) searchFocus.requestFocusIfAttached()
    }

    Box(
        Modifier
            .fillMaxSize()
            .onFocusChanged { homeHasFocus = it.hasFocus }
            .focusProperties {
                onEnter = {
                    val preferred = overlayOpener ?: if (zone == FocusZone.TOP_BAR) searchFocus else capsuleFocus
                    val focused = preferred.requestFocusIfAttached() || searchFocus.requestFocusIfAttached()
                    if (!focused) cancelFocusChange()
                }
            }
            .focusGroup(),
    ) {
        Backdrop(art, state.lowEffects)
        if (shelf != null) {
            Text(
                text = "Recent",
                style = headingStyle,
                modifier = Modifier.offset(x = SHELF_X, y = HEADING_Y),
            )
            RecentShelfRow(
                shelf = shelf,
                selectedIndex = selectedIndex,
                onSelect = { selectedIndex = it },
                selectedFocus = capsuleFocus,
                upFocus = searchFocus,
                tint = art?.glow ?: OverwatchColors.Pill,
                imageLoader = imageLoader,
                onLaunch = { entry ->
                    viewModel.launch(entry) { returnToFirst = true }
                },
                onOpenMenu = { onShellEvent(ShellEvent.OpenMenu) },
                onOpenApps = { onShellEvent(ShellEvent.Choose(MenuItem.APPS)) },
                modifier = Modifier
                    .offset(x = SHELF_X, y = SHELF_Y)
                    .onFocusChanged { if (it.hasFocus) zone = FocusZone.SHELF }
                    .focusGroup(),
            )
            NowLine(
                entry = selectedEntry,
                statLine = { viewModel.statLine(it, now) },
                modifier = Modifier
                    .offset(x = NOW_LINE_X - SCRIM_PAD_X, y = NOW_LINE_Y - SCRIM_PAD_Y)
                    .drawBehind {
                        drawRoundRect(Color.Black.copy(alpha = 0.35f), cornerRadius = CornerRadius(8.dp.toPx()))
                    }
                    .padding(horizontal = SCRIM_PAD_X, vertical = SCRIM_PAD_Y),
            )
        }
        TopBar(
            weather = state.weather,
            network = networkKind,
            now = now,
            searchFocus = searchFocus,
            notificationsFocus = notificationsFocus,
            weatherFocus = weatherFocus,
            downFocus = capsuleFocus,
            onOpenMenu = { onShellEvent(ShellEvent.OpenMenu) },
            onSearch = { openFromTopBar(searchFocus, ShellEvent.OpenSearch) },
            onNotifications = {
                openFromTopBar(notificationsFocus, ShellEvent.OpenQuickAccess(QuickTab.NOTIFICATIONS))
            },
            onWeather = { openFromTopBar(weatherFocus, ShellEvent.OpenQuickAccess(QuickTab.WEATHER)) },
            modifier = Modifier.onFocusChanged { if (it.hasFocus) zone = FocusZone.TOP_BAR },
        )
        MessageBar(state.message, Modifier.align(Alignment.BottomCenter))
    }
}

private val headingStyle = TextStyle(
    color = OverwatchColors.Text,
    fontSize = 17.sp,
    fontWeight = FontWeight.Bold,
    shadow = Shadow(color = Color.Black.copy(alpha = 0.35f), blurRadius = 12f),
)

@Composable
private fun NowLine(entry: ShelfEntry?, statLine: (ShelfEntry) -> String, modifier: Modifier) {
    Crossfade(targetState = entry, animationSpec = tween(NOW_LINE_FADE_MS), modifier = modifier, label = "nowLine") {
        if (it == null) return@Crossfade
        Column {
            Text(
                text = it.app.label,
                color = OverwatchColors.Text,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Image(imageVector = playTriangle, contentDescription = null, modifier = Modifier.size(8.dp))
                Text(
                    text = statLine(it),
                    color = OverwatchColors.StatGreen,
                    fontSize = 7.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.12.em,
                )
            }
        }
    }
}

@Composable
fun MessageBar(message: String?, modifier: Modifier) {
    var lastMessage by remember { mutableStateOf("") }
    if (message != null) lastMessage = message
    AnimatedVisibility(visible = message != null, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Text(
            text = lastMessage,
            color = OverwatchColors.Soft,
            fontSize = 12.sp,
            modifier = Modifier
                .padding(bottom = 28.dp)
                .background(OverwatchColors.QuickAccessPanel, RoundedCornerShape(6.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

private val playTriangle = ImageVector.Builder(
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply { fill("M6 3.5l14 8.5-14 8.5z", OverwatchColors.Green) }.build()
