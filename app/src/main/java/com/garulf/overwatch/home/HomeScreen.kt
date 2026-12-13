package com.garulf.overwatch.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.home.band.BAND_HEIGHT
import com.garulf.overwatch.home.band.BandCardFocus
import com.garulf.overwatch.home.band.LowerBand
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.VideoShelfEntry
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.YouTubeThumb
import com.garulf.overwatch.games.ui.gameBackdrop
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.ui.FlatCrossfade
import com.garulf.overwatch.ui.LocalToastLayer
import com.garulf.overwatch.ui.launcherScreenSize
import com.garulf.overwatch.ui.RectShadow
import com.garulf.overwatch.ui.TOAST_MOTION_MS
import com.garulf.overwatch.ui.rectShadow
import com.garulf.overwatch.ui.footer.FOOTER_HEIGHT
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.UiSound

private enum class FocusZone { SHELF, TOP_BAR, BAND, APPS }

private val SHELF_X = 27.dp
private val HEADING_Y = 36.dp
private val SHELF_Y = 72.dp
private val NOW_LINE_GAP = 9.dp
private const val NOW_LINE_FADE_MS = 140
private val BAND_Y = SHELF_Y + HomeShelf.height + 60.dp
private val BAND_TOP_WHEN_SLID = TOP_BAR_HEIGHT + 30.dp
private val BAND_SLIDE = BAND_Y - BAND_TOP_WHEN_SLID
private val APPS_Y = BAND_Y + BAND_HEIGHT + 27.dp
private const val APPS_ARM_DELAY_MS = 1_000L

internal fun shelfAlpha(slideFraction: Float): Float = (1f - 2f * slideFraction).coerceIn(0f, 1f)
private const val SLIDE_MS = 250

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    network: StateFlow<NetworkKind>,
    imageLoader: ImageLoader,
    backdropLoader: BackdropArtLoader,
    overlayOpen: Boolean,
    onShellEvent: (ShellEvent) -> Unit,
    profile: Profile?,
    onOpenProfiles: () -> Unit,
    onShelfReady: () -> Unit = {},
    noticeCount: Int = 0,
    remote: RemoteStatus? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val networkKind by network.collectAsStateWithLifecycle()
    val now by rememberMinuteTick()

    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var zone by rememberSaveable { mutableStateOf(FocusZone.SHELF) }
    var returnToFirst by rememberSaveable { mutableStateOf(false) }
    var shelfFocusRequests by remember { mutableIntStateOf(0) }
    val capsuleFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val remoteFocus = remember { FocusRequester() }
    val notificationsFocus = remember { FocusRequester() }
    val profileFocus = remember { FocusRequester() }
    val weatherFocus = remember { FocusRequester() }
    val bandPillFocus = remember { FocusRequester() }
    val bandCardFocus = remember { BandCardFocus() }
    val appsFocus = remember { AppsFocus() }
    var appsArmed by rememberSaveable { mutableStateOf(false) }
    val appsDownFocus = remember { { appsFocus.destination() } }
    val inBand = zone == FocusZone.BAND || zone == FocusZone.APPS
    val slide by animateDpAsState(
        targetValue = when (zone) {
            FocusZone.APPS -> maxOf(BAND_SLIDE, APPS_Y + APPS_ROW_HEIGHT + FOOTER_HEIGHT - launcherScreenSize().height)
            FocusZone.BAND -> BAND_SLIDE
            else -> 0.dp
        },
        animationSpec = tween(SLIDE_MS, easing = FastOutSlowInEasing),
        label = "bandSlide",
    )
    val shelfFade = Modifier.graphicsLayer { alpha = shelfAlpha(slide / BAND_SLIDE) }
    var overlayOpener by remember { mutableStateOf<FocusRequester?>(null) }
    val openFromTopBar = { opener: FocusRequester, event: ShellEvent ->
        overlayOpener = opener
        onShellEvent(event)
    }

    val overlayOpenNow by rememberUpdatedState(overlayOpen)
    val shelf = state.shelf
    val currentIndex = remember(shelf, selectedKey, selectedIndex) {
        shelf?.let { resolveSelectedIndex(it, selectedKey, selectedIndex) } ?: selectedIndex
    }
    val selectedEntry = shelf?.getOrNull(currentIndex)
    val hostId by viewModel.hostId.collectAsStateWithLifecycle()
    val backdropSource = remember(selectedEntry, hostId) { selectedEntry?.let { backdropSourceOf(it, hostId.orEmpty()) } }
    val art by rememberBackdropArt(backdropSource, backdropLoader, enabled = !state.lowEffects)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onResume()
        if (returnToFirst) {
            returnToFirst = false
            selectedIndex = 0
            selectedKey = null
            zone = FocusZone.SHELF
            shelfFocusRequests++
        }
    }

    val currentOnShelfReady by rememberUpdatedState(onShelfReady)
    var shelfReadyReported by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(shelf != null) {
        if (shelf != null && !shelfReadyReported) {
            shelfReadyReported = true
            currentOnShelfReady()
        }
    }

    LaunchedEffect(shelf != null, inBand) {
        if (appsArmed) return@LaunchedEffect
        if (inBand) {
            appsArmed = true
        } else if (shelf != null) {
            delay(APPS_ARM_DELAY_MS)
            appsArmed = true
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

    LaunchedEffect(shelf) {
        val items = shelf ?: return@LaunchedEffect
        val removed = selectionRemoved(items, selectedKey)
        val clamped = selectedIndex > (items.size - 1).coerceAtLeast(0)
        selectedIndex = currentIndex
        selectedKey = items.getOrNull(currentIndex)?.itemKey
        val lostFocus = removed || clamped || items.isEmpty()
        if (lostFocus && zone == FocusZone.SHELF && !overlayOpenNow) shelfFocusRequests++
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

    BackHandler(enabled = inBand && !overlayOpen) { capsuleFocus.requestFocusIfAttached() }
    FooterScreenHints(homeFooterHints(onTopBar = zone == FocusZone.TOP_BAR, inBand = inBand)) {
        Box(
            Modifier
                .fillMaxSize()
                .focusProperties {
                    onEnter = {
                        val opener = overlayOpener
                        val preferred = when {
                            opener != null -> opener.requestFocusIfAttached()
                            zone == FocusZone.TOP_BAR -> false
                            zone == FocusZone.APPS ->
                                appsFocus.requestFocus() || bandCardFocus.requestFocus() || bandPillFocus.requestFocusIfAttached()
                            zone == FocusZone.BAND -> bandCardFocus.requestFocus() || bandPillFocus.requestFocusIfAttached()
                            else -> capsuleFocus.requestFocusIfAttached()
                        }
                        if (!preferred && !searchFocus.requestFocusIfAttached()) cancelFocusChange()
                    }
                }
                .focusGroup(),
        ) {
            Backdrop(art, state.lowEffects)
            if (shelf != null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            clipRect(top = if (slide > 0.dp) TOP_BAR_HEIGHT.toPx() else 0f) { this@drawWithContent.drawContent() }
                        }
                        .offset { IntOffset(0, -slide.roundToPx()) },
                ) {
                    Text(
                        text = "Recent",
                        style = headingStyle,
                        modifier = Modifier.offset(x = SHELF_X, y = HEADING_Y).then(shelfFade),
                    )
                    RecentShelfRow(
                        shelf = shelf,
                        selectedIndex = currentIndex,
                        onSelect = {
                            selectedIndex = it
                            selectedKey = shelf.getOrNull(it)?.itemKey
                        },
                        selectedFocus = capsuleFocus,
                        upFocus = searchFocus,
                        downFocus = bandPillFocus,
                        tint = art?.takeIf { it.key == backdropSource?.key }?.glow ?: OverwatchColors.Pill,
                        imageLoader = imageLoader,
                        hostId = hostId,
                        onLaunch = { entry ->
                            viewModel.open(entry) { returnToFirst = true }
                        },
                        onOpenMenu = { onShellEvent(ShellEvent.OpenMenu) },
                        onOpenApps = { onShellEvent(ShellEvent.Choose(MenuItem.APPS)) },
                        modifier = Modifier
                            .offset(x = SHELF_X, y = SHELF_Y)
                            .then(shelfFade)
                            .onFocusChanged { if (it.hasFocus) zone = FocusZone.SHELF }
                            .focusGroup(),
                    )
                    NowLine(
                        target = selectedEntry?.let { NowLineTarget(it, SHELF_X + HomeShelf.selectedX(currentIndex)) },
                        statLine = { viewModel.statLine(it, now) },
                        modifier = Modifier.offset(y = SHELF_Y + HomeShelf.height + NOW_LINE_GAP).then(shelfFade),
                    )
                    LowerBand(
                        band = viewModel.band,
                        imageLoader = imageLoader,
                        pillFocus = bandPillFocus,
                        cardFocus = bandCardFocus,
                        upFocus = capsuleFocus,
                        onOpen = { card -> viewModel.open(card.target) },
                        isActive = { zone == FocusZone.BAND && !overlayOpenNow },
                        downFocus = appsDownFocus,
                        modifier = Modifier
                            .offset(y = BAND_Y)
                            .onFocusChanged { if (it.hasFocus) zone = FocusZone.BAND },
                    )
                    AppsRow(
                        apps = viewModel.appsRow,
                        armed = { appsArmed },
                        imageLoader = imageLoader,
                        focus = appsFocus,
                        onUp = { bandCardFocus.requestFocus() || bandPillFocus.requestFocusIfAttached() },
                        onOpenApp = { viewModel.openApp(it) },
                        onOpenAllApps = { onShellEvent(ShellEvent.Choose(MenuItem.APPS)) },
                        onOpenMenu = { onShellEvent(ShellEvent.OpenMenu) },
                        isActive = { zone == FocusZone.APPS && !overlayOpenNow },
                        modifier = Modifier
                            .offset(y = APPS_Y)
                            .onFocusChanged { if (it.hasFocus) zone = FocusZone.APPS },
                    )
                }
            }
            TopBar(
                weather = state.weather,
                network = networkKind,
                remote = remote,
                remoteFocus = remoteFocus,
                onRemote = { openFromTopBar(remoteFocus, ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS)) },
                now = now,
                searchFocus = searchFocus,
                focusable = shelf != null,
                notificationsFocus = notificationsFocus,
                weatherFocus = weatherFocus,
                downFocus = capsuleFocus,
                onOpenMenu = { onShellEvent(ShellEvent.OpenMenu) },
                onSearch = { openFromTopBar(searchFocus, ShellEvent.OpenSearch) },
                onNotifications = {
                    openFromTopBar(notificationsFocus, ShellEvent.OpenQuickAccess(QuickTab.NOTIFICATIONS))
                },
                onWeather = { openFromTopBar(weatherFocus, ShellEvent.OpenQuickAccess(QuickTab.WEATHER)) },
                badgeCount = noticeCount,
                profile = profile,
                profileFocus = profileFocus,
                onProfiles = {
                    overlayOpener = profileFocus
                    onOpenProfiles()
                },
                modifier = Modifier.onFocusChanged { if (it.hasFocus) zone = FocusZone.TOP_BAR },
            )
            MessageBar(state.message, Modifier.align(Alignment.BottomEnd))
        }
    }
}

/** Back only does something in the band or the apps row, where it returns to the shelf; Home's root is the end of the Back stack. */
internal fun homeFooterHints(onTopBar: Boolean, inBand: Boolean): List<FooterHint> = listOf(
    FooterHint.search(),
    FooterHint.ok(if (onTopBar) "Select" else "Open"),
    if (inBand) FooterHint.back("Back") else FooterHint.hidden(FooterButton.Back),
)

/** The index of the keyed item after a reorder or removal; a removed key falls back to the clamped old index. */
internal fun resolveSelectedIndex(shelf: List<ShelfItem>, key: String?, fallbackIndex: Int): Int {
    val keyed = key?.let { k -> shelf.indexOfFirst { it.itemKey == k } } ?: -1
    return if (keyed >= 0) keyed else fallbackIndex.coerceIn(0, (shelf.size - 1).coerceAtLeast(0))
}

internal fun selectionRemoved(shelf: List<ShelfItem>, key: String?): Boolean =
    key != null && shelf.none { it.itemKey == key }

private fun backdropSourceOf(item: ShelfItem, hostId: String): BackdropSource? = when (item) {
    is ShelfEntry -> AppBackdrop(item.app)
    is MediaShelfEntry -> widePath(item.item)?.let { ImageBackdrop(PlexArt(it, PlexArtSizes.WIDE)) }
    is GameShelfEntry -> gameBackdrop(item.entry, hostId)
    is VideoShelfEntry -> ImageBackdrop(YouTubeThumb(item.video.videoId, ThumbKind.WIDE))
}

private val headingStyle = TextStyle(
    color = OverwatchColors.Soft.copy(alpha = 0.85f),
    fontSize = 20.sp,
    fontWeight = FontWeight.Medium,
)

private fun nowTitle(item: ShelfItem): String = when (item) {
    is ShelfEntry -> item.app.label
    is MediaShelfEntry -> mediaTitle(item.item)
    is GameShelfEntry -> item.entry.title
    is VideoShelfEntry -> item.video.title
}

/** The title and stat line under the selected capsule, left-aligned at [x] on screen. */
private data class NowLineTarget(val entry: ShelfItem, val x: Dp)

@Composable
private fun NowLine(target: NowLineTarget?, statLine: (ShelfItem) -> String, modifier: Modifier) {
    FlatCrossfade(targetState = target, durationMillis = NOW_LINE_FADE_MS, modifier = modifier) {
        if (it == null) return@FlatCrossfade
        Column(Modifier.offset(x = it.x)) {
            Text(
                text = nowTitle(it.entry),
                color = OverwatchColors.Text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.padding(top = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Image(imageVector = playTriangle, contentDescription = null, modifier = Modifier.size(8.dp))
                Text(
                    text = statLine(it.entry),
                    color = OverwatchColors.Muted,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.12.em,
                )
            }
        }
    }
}

@Composable
fun MessageBar(message: String?, modifier: Modifier) {
    val layer = LocalToastLayer.current
    if (layer == null) {
        ToastBar(message, modifier)
        return
    }
    if (message == null) return
    DisposableEffect(layer, message, modifier) {
        layer.modifier = modifier
        layer.message = message
        onDispose { if (layer.message == message) layer.message = null }
    }
}

data class ToastContent(val body: String, val title: String? = null, val icon: ImageBitmap? = null)

@Composable
internal fun ToastBar(message: String?, modifier: Modifier) = ToastBar(message?.let { ToastContent(it) }, modifier)

@Composable
internal fun ToastBar(content: ToastContent?, modifier: Modifier) {
    val sounds = LocalUiSounds.current
    LaunchedEffect(content, sounds) { if (content != null) sounds.play(UiSound.TOAST) }
    var lastContent by remember { mutableStateOf(ToastContent("")) }
    if (content != null) lastContent = content
    AnimatedVisibility(
        visible = content != null,
        enter = slideInHorizontally(tween(TOAST_MOTION_MS, easing = ToastEasing)) { it },
        exit = fadeOut(tween(TOAST_MOTION_MS)),
        modifier = modifier.padding(bottom = TOAST_BOTTOM),
    ) {
        Row(
            modifier = Modifier
                .width(TOAST_WIDTH)
                .heightIn(min = TOAST_MIN_HEIGHT)
                .rectShadow(ToastShadow)
                .background(OverwatchColors.Deep)
                .padding(horizontal = 9.dp, vertical = 3.75.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            lastContent.icon?.let { icon ->
                Image(icon, contentDescription = null, modifier = Modifier.padding(end = 9.dp).size(TOAST_ICON))
            }
            Column {
                lastContent.title?.let { title ->
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = lastContent.body,
                    color = OverwatchColors.Soft,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val ToastEasing = CubicBezierEasing(0f, 0.73f, 0.48f, 1f)
private val TOAST_WIDTH = 225.dp
private val TOAST_ICON = 30.dp
private val TOAST_MIN_HEIGHT = 30.dp
private val TOAST_BOTTOM = 37.5.dp
private val ToastShadow = RectShadow(Color.Black.copy(alpha = 0.5f), blurRadius = 15.dp)

private val playTriangle = ImageVector.Builder(
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply { fill("M6 3.5l14 8.5-14 8.5z", OverwatchColors.Green) }.build()
