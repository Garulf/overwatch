package com.garulf.overwatch.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.apps.ui.AppRecovery
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.ui.LocalArtwork
import com.garulf.overwatch.home.band.BandFocus
import com.garulf.overwatch.home.band.BandRowKind
import com.garulf.overwatch.home.band.LowerBand
import com.garulf.overwatch.home.band.ROW_HEADING_STYLE
import com.garulf.overwatch.home.band.bandOffset
import com.garulf.overwatch.next.ui.NextNotice
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.ui.LocalPairedTvs
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ResumeShelfEntry
import com.garulf.overwatch.shelf.withResumeCard
import com.garulf.overwatch.shelf.VideoShelfEntry
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.YouTubeThumb
import com.garulf.overwatch.games.ui.gameBackdrop
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.ui.FlatCrossfade
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.LocalProfilePickerOpen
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.UiSound

private enum class FocusZone { SHELF, TOP_BAR, BAND }

private val HEADING_Y = 40.5.dp
private val SHELF_Y = 73.5.dp
private val NOW_LINE_GAP = 7.5.dp
private const val RECENT_VISIBLE_MS = 8_000L
private const val NOW_LINE_FADE_MS = 140
private val BAND_TOP_WHEN_SLID = TOP_BAR_HEIGHT + 30.dp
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
    updatePending: Boolean = false,
    onUpdate: () -> Unit = {},
    recentRequests: Flow<Unit> = emptyFlow(),
    onShelfFocused: () -> Unit = {},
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
    val bandFocus = remember { BandFocus() }
    val shelfDownFocus = remember { { bandFocus.entry() ?: FocusRequester.Cancel } }
    var appsArmed by rememberSaveable { mutableStateOf(false) }
    val inBand = zone == FocusZone.BAND
    val screen = launcherScreenSize()
    val layout = remember(screen, state.recentPortraits) { ShelfLayout(screen.width, screen.height, state.recentPortraits) }
    val bandY = SHELF_Y + layout.height + 73.5.dp
    val bandSlide = bandY - BAND_TOP_WHEN_SLID
    val available = screen.height - FOOTER_HEIGHT - BAND_TOP_WHEN_SLID
    var showHeading by remember { mutableStateOf(true) }
    LaunchedEffect(showHeading) {
        if (showHeading) {
            delay(RECENT_VISIBLE_MS)
            showHeading = false
        }
    }
    LaunchedEffect(viewModel, inBand) { viewModel.browsingRows(inBand) }
    val slide by animateDpAsState(
        targetValue = if (inBand) bandSlide + bandOffset(bandFocus.order, bandFocus.focusedRow, available) else 0.dp,
        animationSpec = tween(SLIDE_MS, easing = FastOutSlowInEasing),
        label = "bandSlide",
    )
    val shelfFade = Modifier.graphicsLayer { alpha = shelfAlpha(slide / bandSlide) }
    var overlayOpener by remember { mutableStateOf<FocusRequester?>(null) }
    val openFromTopBar = { opener: FocusRequester, event: ShellEvent ->
        overlayOpener = opener
        onShellEvent(event)
    }

    val overlayOpenNow by rememberUpdatedState(overlayOpen)
    val container = LocalPairedTvs.current
    val media = container?.pairedTvs?.media
    val active = container?.profileSession?.active?.collectAsStateWithLifecycle()?.value
    val offer = if (LocalProfilePickerOpen.current || active != profile?.id) null
    else media?.card?.collectAsStateWithLifecycle()?.value
    val shelf = remember(state.shelf, state.visibleApps, offer, profile?.id, state.recent) {
        state.shelf?.withResumeCard(offer?.takeUnless { "offer:${it.id}" in state.recent.dismissed }, profile?.id?.value, state.visibleApps)
    }
    var menuKey by remember(profile?.id) { mutableStateOf<String?>(null) }
    val menuItem = menuKey?.let { key -> shelf?.firstOrNull { it.itemKey == key } }
    val pickerOpen = LocalProfilePickerOpen.current
    if (menuItem != null && !pickerOpen && !overlayOpen) {
        RecentOptions(
            title = nowTitle(menuItem),
            entry = menuItem,
            onDismiss = { menuKey = null },
            onOpen = { viewModel.open(menuItem, resumeHere = { media?.resume(it) }) { returnToFirst = true } },
            onResume = { viewModel.playPlex(it) { returnToFirst = true } },
            onDetails = viewModel::details,
            onRemove = { viewModel.dismiss(menuItem) },
        )
    } else if (menuKey != null) {
        LaunchedEffect(menuKey) { menuKey = null }
    }
    val resumeKey = (shelf?.firstOrNull() as? ResumeShelfEntry)?.itemKey
    var previousResumeKey by remember { mutableStateOf<String?>(null) }
    val currentIndex = remember(shelf, selectedKey, selectedIndex) {
        shelf?.let { resolveSelectedIndex(it, selectedKey, selectedIndex) } ?: selectedIndex
    }
    val selectedEntry = shelf?.getOrNull(currentIndex)
    val hostId by viewModel.hostId.collectAsStateWithLifecycle()
    val artChoices = selectedEntry?.let { LocalArtwork.current[it.itemKey] }
    val backdropSource = remember(selectedEntry, hostId, artChoices) {
        val custom = artChoices?.get(GridKind.HERO) ?: artChoices?.get(GridKind.HEADER)
        if (custom != null) ImageBackdrop(custom) else selectedEntry?.let { backdropSourceOf(it, hostId.orEmpty()) }
    }
    val theme by rememberHomeTheme(profile?.id)
    val needsArt = theme.dynamic || theme.background == HomeBackground.ART || theme.background == HomeBackground.DIM
    val art by rememberBackdropArt(backdropSource, backdropLoader, enabled = !state.lowEffects && needsArt)
    val glow = art?.takeIf { it.key == backdropSource?.key }?.glow

    fun selectMostRecent() {
        selectedIndex = 0
        selectedKey = null
        zone = FocusZone.SHELF
        shelfFocusRequests++
    }

    LifecycleResumeEffect(viewModel) {
        onPauseOrDispose { viewModel.cancelShuffle() }
    }
    if (!LocalProfilePickerOpen.current) {
        if (!overlayOpen && inBand && bandFocus.focusedRow == BandRowKind.WATCH_LATER) {
            LifecycleResumeEffect(viewModel) {
                onPauseOrDispose { viewModel.cancelSavedOpen() }
            }
        }
        LifecycleResumeEffect(viewModel) {
            viewModel.showRecommendations()
            onPauseOrDispose { viewModel.hideRecommendations() }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onResume()
        if (returnToFirst) {
            returnToFirst = false
            selectMostRecent()
        }
    }

    val discoveryIssue by viewModel.appDiscoveryIssue.collectAsStateWithLifecycle()
    val recovery = discoveryIssue.takeIf { shelf == null }
    val homeReady = shelf != null || recovery != null
    val currentOnShelfReady by rememberUpdatedState(onShelfReady)
    var shelfReadyReported by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(homeReady) {
        if (homeReady && !shelfReadyReported) {
            shelfReadyReported = true
            currentOnShelfReady()
        }
    }

    var shelfFocused by remember { mutableStateOf(false) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(shelfFocused, windowFocused, overlayOpen) {
        if (shelfFocused && windowFocused && !overlayOpen) onShelfFocused()
    }

    val appsFirst = bandFocus.order.firstOrNull() == BandRowKind.APPS
    LaunchedEffect(shelf != null, inBand, appsFirst) {
        if (appsArmed) return@LaunchedEffect
        if (inBand) {
            appsArmed = true
        } else if (shelf != null) {
            if (appsFirst) withFrameNanos {} else delay(APPS_ARM_DELAY_MS)
            appsArmed = true
        }
    }

    var initialFocusDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(shelf == null, recovery != null, overlayOpen) {
        if (!homeReady || overlayOpen) return@LaunchedEffect
        if (recovery != null || !initialFocusDone) {
            initialFocusDone = shelf != null
            shelfFocusRequests++
        }
    }

    LaunchedEffect(shelf) {
        val items = shelf ?: return@LaunchedEffect
        val removed = selectionRemoved(items, selectedKey)
        val replaced = selectedKey != null && previousResumeKey != resumeKey &&
            (selectedKey == previousResumeKey || selectedKey == resumeKey)
        previousResumeKey = resumeKey
        val clamped = selectedIndex > (items.size - 1).coerceAtLeast(0)
        selectedIndex = currentIndex
        selectedKey = items.getOrNull(currentIndex)?.itemKey
        val lostFocus = replaced || removed || clamped || items.isEmpty()
        if (lostFocus && zone == FocusZone.SHELF && !overlayOpenNow) shelfFocusRequests++
    }

    val onMostRecentNow by rememberUpdatedState(zone == FocusZone.SHELF && currentIndex == 0)
    val currentOnShellEvent by rememberUpdatedState(onShellEvent)
    LaunchedEffect(recentRequests) {
        recentRequests.collect {
            if (overlayOpenNow) return@collect
            when (homePressAction(onMostRecentNow)) {
                HomePress.SELECT_MOST_RECENT -> selectMostRecent()
                HomePress.OPEN_MENU -> currentOnShellEvent(ShellEvent.OpenMenu)
            }
        }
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

    BackHandler(enabled = zone != FocusZone.SHELF && !overlayOpen) { capsuleFocus.requestFocusIfAttached() }
    HomeColors(theme, glow) {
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
                                zone == FocusZone.BAND -> bandFocus.requestFocus() || capsuleFocus.requestFocusIfAttached()
                                else -> capsuleFocus.requestFocusIfAttached()
                            }
                            if (!preferred && !searchFocus.requestFocusIfAttached()) cancelFocusChange()
                        }
                    }
                    .focusGroup(),
            ) {
                HomeBackdrop(theme, art, state.lowEffects)
                if (recovery != null) {
                    AppRecovery(
                        issue = recovery,
                        retryFocus = capsuleFocus,
                        onRetry = viewModel::retryApps,
                        onSettings = { onShellEvent(ShellEvent.Choose(MenuItem.SETTINGS)) },
                        onOpenMenu = { onShellEvent(ShellEvent.OpenMenu) },
                    )
                }
                if (shelf != null) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                clipRect(top = if (slide > 0.dp) TOP_BAR_HEIGHT.toPx() else 0f) { this@drawWithContent.drawContent() }
                            }
                            .offset { IntOffset(0, -slide.roundToPx()) },
                    ) {
                        RecentHeading(showHeading, Modifier.offset(x = layout.inset, y = HEADING_Y).then(shelfFade))
                        RecentShelfRow(
                            shelf = shelf,
                            layout = layout,
                            selectedIndex = currentIndex,
                            onSelect = {
                                showHeading = true
                                selectedIndex = it
                                selectedKey = shelf.getOrNull(it)?.itemKey
                            },
                            selectedFocus = capsuleFocus,
                            upFocus = searchFocus,
                            downFocus = shelfDownFocus,
                            tint = glow ?: com.garulf.overwatch.ui.theme.LocalAccent.current,
                            imageLoader = imageLoader,
                            hostId = hostId,
                            preferences = state.recent,
                            onOptions = { menuKey = it.itemKey },
                            onRemove = viewModel::dismiss,
                            onLaunch = { entry ->
                                viewModel.open(entry, resumeHere = { media?.resume(it) }) { returnToFirst = true }
                            },
                            onOpenMenu = { onShellEvent(ShellEvent.OpenMenu) },
                            onOpenApps = { onShellEvent(ShellEvent.Choose(MenuItem.APPS)) },
                            modifier = Modifier
                                .offset(x = layout.inset, y = SHELF_Y)
                                .then(shelfFade)
                                .onFocusChanged {
                                    shelfFocused = it.hasFocus
                                    if (it.hasFocus) zone = FocusZone.SHELF
                                }
                                .focusGroup(),
                        )
                        NowLine(
                            target = selectedEntry?.let {
                                NowLineTarget(nowTitle(it), viewModel.statLine(it, now), layout.selectedX(currentIndex, shelf.size))
                            },
                            modifier = Modifier.offset(y = SHELF_Y + layout.height + NOW_LINE_GAP).then(shelfFade),
                        )
                        LowerBand(
                            band = viewModel.band,
                            imageLoader = imageLoader,
                            focus = bandFocus,
                            upFocus = capsuleFocus,
                            onOpen = { card -> viewModel.open(card) },
                            onOpenMenu = { onShellEvent(ShellEvent.OpenMenu) },
                            isActive = { zone == FocusZone.BAND && !overlayOpenNow },
                            appsRow = { isActive, onFocused ->
                                AppsRow(
                                    apps = viewModel.appsRow,
                                    armed = { appsArmed },
                                    imageLoader = imageLoader,
                                    focus = bandFocus,
                                    onFocused = onFocused,
                                    onOpenApp = { viewModel.openApp(it) },
                                    onOpenAllApps = { onShellEvent(ShellEvent.Choose(MenuItem.APPS)) },
                                    onOpenMenu = { onShellEvent(ShellEvent.OpenMenu) },
                                    isActive = isActive,
                                )
                            },
                            modifier = Modifier
                                .offset(y = bandY)
                                .onFocusChanged { if (it.hasFocus) zone = FocusZone.BAND }
                                .focusGroup(),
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
                    updatePending = updatePending,
                    onUpdate = onUpdate,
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
}

internal enum class HomePress { SELECT_MOST_RECENT, OPEN_MENU }

/** A Home press on the main page first selects the most recent tile; pressed again there, it opens the side menu. */
internal fun homePressAction(onMostRecent: Boolean): HomePress =
    if (onMostRecent) HomePress.OPEN_MENU else HomePress.SELECT_MOST_RECENT

internal fun homeFooterHints(onTopBar: Boolean, inBand: Boolean): List<FooterHint> = listOf(
    FooterHint.search(),
    FooterHint.ok(if (onTopBar) "Select" else "Open"),
    if (onTopBar || inBand) FooterHint.back("Back") else FooterHint.hidden(FooterButton.Back),
)

/** The index of the keyed item after a reorder or removal; a removed key falls back to the clamped old index. */
internal fun resolveSelectedIndex(shelf: List<ShelfItem>, key: String?, fallbackIndex: Int): Int {
    val keyed = key?.let { k -> shelf.indexOfFirst { it.itemKey == k } } ?: -1
    return if (keyed >= 0) keyed else fallbackIndex.coerceIn(0, (shelf.size - 1).coerceAtLeast(0))
}

internal fun selectionRemoved(shelf: List<ShelfItem>, key: String?): Boolean =
    key != null && shelf.none { it.itemKey == key }

private fun backdropSourceOf(item: ShelfItem, hostId: String): BackdropSource? = when (item) {
    is ResumeShelfEntry -> item.matched?.let { backdropSourceOf(it, hostId) } ?: AppBackdrop(item.app)
    is ShelfEntry -> AppBackdrop(item.app)
    is MediaShelfEntry -> widePath(item.item)?.let { ImageBackdrop(PlexArt(it, PlexArtSizes.WIDE)) }
    is GameShelfEntry -> gameBackdrop(item.entry, hostId)
    is VideoShelfEntry -> ImageBackdrop(YouTubeThumb(item.video.videoId, ThumbKind.WIDE))
}

@Composable
private fun RecentHeading(visible: Boolean, modifier: Modifier) {
    val duration = if (LocalLowEffects.current) 0 else 500
    val ease = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(tween(duration, easing = ease)) + slideInVertically(tween(duration, easing = ease)) { it / 28 },
        exit = fadeOut(tween(duration, easing = ease)) + slideOutVertically(tween(duration, easing = ease)) { -it / 28 },
    ) {
        Text("Recent", style = ROW_HEADING_STYLE)
    }
}

private fun nowTitle(item: ShelfItem): String = when (item) {
    is ResumeShelfEntry -> item.card.title
    is ShelfEntry -> item.app.label
    is MediaShelfEntry -> mediaTitle(item.item)
    is GameShelfEntry -> item.entry.title
    is VideoShelfEntry -> item.video.title
}

/** The title and stat line under the selected capsule, left-aligned at [x] on screen. */
private data class NowLineTarget(val title: String, val stat: String, val x: Dp)

@Composable
private fun NowLine(target: NowLineTarget?, modifier: Modifier) {
    val instant = LocalLowEffects.current
    FlatCrossfade(targetState = target, durationMillis = if (instant) 0 else NOW_LINE_FADE_MS, modifier = modifier) {
        if (it == null) return@FlatCrossfade
        Column(Modifier.padding(start = it.x, end = 12.dp)) {
            Text(
                text = it.title,
                modifier = Modifier.testTag("home_selected_title"),
                color = OverwatchColors.Text,
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.5.dp),
            ) {
                Image(imageVector = playTriangle, contentDescription = null, modifier = Modifier.size(9.dp))
                Text(
                    text = it.stat,
                    color = OverwatchColors.MenuIdle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.375.sp,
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

data class ToastContent(
    val body: String,
    val title: String? = null,
    val icon: ImageBitmap? = null,
    val family: NoticeFamily? = null,
)

@Composable
internal fun ToastBar(message: String?, modifier: Modifier) = ToastBar(message?.let { ToastContent(it) }, modifier)

@Composable
internal fun ToastBar(content: ToastContent?, modifier: Modifier) {
    val sounds = LocalUiSounds.current
    LaunchedEffect(content, sounds) { if (content != null) sounds.play(UiSound.TOAST) }
    var lastContent by remember { mutableStateOf(ToastContent("")) }
    if (content != null) lastContent = content
    if (interfaceStyle() == InterfaceStyle.NEXT) {
        NextNotice(content != null, lastContent, modifier)
        return
    }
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
