package com.garulf.overwatch.next.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.apps.ui.AppRecovery
import com.garulf.overwatch.games.ui.LocalTileOptions
import com.garulf.overwatch.home.HomeViewModel
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.RecentOptions
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.home.band.BandRowKind
import com.garulf.overwatch.home.band.HomeBand
import com.garulf.overwatch.home.band.LOADING_BAND
import com.garulf.overwatch.home.band.LocalLayout
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.live.rememberClockTime
import com.garulf.overwatch.next.live.tiles
import com.garulf.overwatch.next.stage.LitStage
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.NextMenu
import com.garulf.overwatch.next.ui.NextRows
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.next.ui.nextLabel
import com.garulf.overwatch.next.ui.onMenuKey
import com.garulf.overwatch.next.ui.rememberNextRowsFocus
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.settings.ui.LocalPairedTvs
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.shelf.withResumeCard
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.ui.LocalDisplay
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import com.garulf.overwatch.ui.launcherScreenSize
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/** The band is back to loading after a while out of sight. Until it has loaded again, the rows stay as they were left. */
private class LastBand {
    private var last = LOADING_BAND

    fun after(latest: HomeBand): HomeBand {
        if (latest.loaded) last = latest
        return last
    }
}

private enum class NextZone { BAR, HERO, ROWS }

private const val BAND_WAIT_MS = 1_000L
private const val FOCUS_ATTEMPTS = 3
private val RESTING_ROWS_Y = 380.dp
private val ROW_PEEK = 160.dp
private val MENU_TOP = 78.dp

/** Opens the movie night or game night dialog for a section, from wherever sections are listed. */
internal val LocalNightRequest = staticCompositionLocalOf<((MenuItem) -> Unit)?> { null }

@Composable
internal fun NextHomeScreen(
    viewModel: HomeViewModel,
    network: StateFlow<NetworkKind>,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    overlayOpen: Boolean,
    onShellEvent: (ShellEvent) -> Unit,
    profile: Profile?,
    onOpenProfiles: () -> Unit,
    onReady: () -> Unit = {},
    noticeCount: Int = 0,
    remote: RemoteStatus? = null,
    updatePending: Boolean = false,
    onUpdate: () -> Unit = {},
    recentRequests: Flow<Unit> = emptyFlow(),
    onContentFocused: () -> Unit = {},
    live: HomeLive? = null,
) {
    NextScreen {
        NextHomeContent(
            viewModel, network, imageLoader, sceneLoader, overlayOpen, onShellEvent, profile, onOpenProfiles,
            onReady, noticeCount, remote, updatePending, onUpdate, recentRequests, onContentFocused, live,
        )
    }
}

@Composable
private fun NextHomeContent(
    viewModel: HomeViewModel,
    network: StateFlow<NetworkKind>,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    overlayOpen: Boolean,
    onShellEvent: (ShellEvent) -> Unit,
    profile: Profile?,
    onOpenProfiles: () -> Unit,
    onReady: () -> Unit,
    noticeCount: Int,
    remote: RemoteStatus?,
    updatePending: Boolean,
    onUpdate: () -> Unit,
    recentRequests: Flow<Unit>,
    onContentFocused: () -> Unit,
    live: HomeLive?,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val latestBand by viewModel.band.collectAsStateWithLifecycle()
    val band = remember(viewModel) { LastBand() }.after(latestBand)
    val apps by viewModel.appsRow.collectAsStateWithLifecycle()
    val hostId by viewModel.hostId.collectAsStateWithLifecycle()
    val networkKind by network.collectAsStateWithLifecycle()
    val now by rememberMinuteTick()
    val pickerOpen = LocalProfilePickerOpen.current
    val overlayOpenNow by rememberUpdatedState(overlayOpen)

    val container = LocalPairedTvs.current
    val media = container?.pairedTvs?.media
    val activeProfile = container?.profileSession?.active?.collectAsStateWithLifecycle()?.value
    val offer = if (pickerOpen || activeProfile != profile?.id) null else media?.card?.collectAsStateWithLifecycle()?.value
    val shelf = remember(state.shelf, state.visibleApps, offer, profile?.id, state.recent) {
        state.shelf?.withResumeCard(offer?.takeUnless { "offer:${it.id}" in state.recent.dismissed }, profile?.id?.value, state.visibleApps)
    }

    val liveNow = live?.takeIf { band.rows.any { it.kind == BandRowKind.LIVE } }?.let { rememberLiveNow(it, now.toEpochMilli()) }
    val latestRows = remember(shelf, band, apps, now, liveNow) {
        shelf?.let { items -> nextRows(items, band, apps, liveNow) { viewModel.statLine(it, now) } }.orEmpty()
    }
    var rows by remember { mutableStateOf(latestRows) }
    val slides = remember(latestRows) { heroSlides(latestRows) }
    var slideKey by rememberSaveable { mutableStateOf<String?>(null) }
    val slide = slides.firstOrNull { it.key == slideKey } ?: slides.firstOrNull()

    var zone by rememberSaveable { mutableStateOf(NextZone.HERO) }
    val rowsFocus = rememberNextRowsFocus()
    val featuredRow = LocalDisplay.current.featuredRow
    val heroFocus = remember { HeroFocus() }
    val heroLanding = if (featuredRow) heroFocus.featured else heroFocus.primary
    val tileOptions = LocalTileOptions.current
    val barFocus = remember { NextBarFocus() }
    var focusRequests by remember { mutableIntStateOf(0) }
    var overlayOpener by remember { mutableStateOf<FocusRequester?>(null) }
    var moreOpen by remember { mutableStateOf(false) }
    val heroShown = slide != null && zone != NextZone.ROWS

    val discoveryIssue by viewModel.appDiscoveryIssue.collectAsStateWithLifecycle()
    val recovery = discoveryIssue.takeIf { shelf == null }
    val recoveryFocus = remember { FocusRequester() }
    var bandWaited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(BAND_WAIT_MS)
        bandWaited = true
    }
    val ready = recovery != null || (shelf != null && (band.loaded || bandWaited))

    // A row that loads late must not change the slide someone is about to open.
    LaunchedEffect(ready, slide?.key) {
        if (ready && slides.none { it.key == slideKey }) slideKey = slide?.key
    }

    fun rowsDestination(): FocusRequester? = rowsFocus.destination(rows.getOrNull(rowsFocus.rowIndex(rows)))

    fun focusHome(): Boolean {
        overlayOpener?.let { if (it.requestFocusIfAttached()) return true }
        if (recovery != null) return recoveryFocus.requestFocusIfAttached()
        val preferred = when (zone) {
            NextZone.BAR -> barFocus.destination()
            NextZone.HERO -> heroLanding.takeIf { slide != null }
            NextZone.ROWS -> rowsDestination()
        }
        return preferred?.requestFocusIfAttached() == true ||
            (slide != null && heroLanding.requestFocusIfAttached()) ||
            rowsDestination()?.requestFocusIfAttached() == true
    }

    LaunchedEffect(focusRequests) {
        if (focusRequests == 0) return@LaunchedEffect
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (overlayOpenNow || focusHome()) return@LaunchedEffect
        }
    }

    LaunchedEffect(latestRows) {
        if (zone == NextZone.ROWS && !overlayOpenNow) {
            rowsFocus.replacementRow(rows, latestRows)?.let {
                rowsFocus.moveTo(it)
                focusRequests++
            }
        }
        val moved = rowsFocus.movedCard(BandRowKind.LIVE.name, rows, latestRows)
        rows = latestRows
        if (moved == null || zone != NextZone.ROWS || overlayOpenNow) return@LaunchedEffect
        withFrameNanos {}
        latestRows.firstOrNull { it.key == BandRowKind.LIVE.name }?.let { rowsFocus.startAt(it, moved) }
        focusRequests++
    }

    val currentOnReady by rememberUpdatedState(onReady)
    var readyReported by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ready) {
        if (ready && !readyReported) {
            readyReported = true
            currentOnReady()
        }
    }

    var focusedOnce by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ready, recovery != null, overlayOpen) {
        if (!ready || overlayOpen) return@LaunchedEffect
        if (recovery != null || !focusedOnce) {
            focusedOnce = shelf != null
            focusRequests++
        }
    }
    LaunchedEffect(ready, slide == null, featuredRow, slide?.canPlay == true) {
        if (!ready || zone != NextZone.HERO) return@LaunchedEffect
        if (slide == null) zone = NextZone.ROWS
        focusRequests++
    }

    LaunchedEffect(overlayOpen) {
        if (overlayOpen || overlayOpener == null) return@LaunchedEffect
        withFrameNanos {}
        overlayOpener?.requestFocusIfAttached()
        overlayOpener = null
    }

    var contentReached by remember { mutableStateOf(false) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(contentReached, windowFocused, overlayOpen) {
        if (contentReached && windowFocused && !overlayOpen) onContentFocused()
    }

    val inChosenRows = zone == NextZone.ROWS && rowsFocus.row !in recentRows
    LaunchedEffect(viewModel, inChosenRows) { viewModel.browsingRows(inChosenRows) }
    LifecycleResumeEffect(viewModel) {
        onPauseOrDispose { viewModel.cancelShuffle() }
    }
    if (!pickerOpen) {
        if (!overlayOpen && zone == NextZone.ROWS && rowsFocus.row == BandRowKind.WATCH_LATER.name) {
            LifecycleResumeEffect(viewModel) {
                onPauseOrDispose { viewModel.cancelSavedOpen() }
            }
        }
        LifecycleResumeEffect(viewModel) {
            viewModel.showRecommendations()
            onPauseOrDispose { viewModel.hideRecommendations() }
        }
    }

    var startOverRow by rememberSaveable { mutableStateOf<String?>(null) }
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onResume()
        resumes++
    }
    LaunchedEffect(resumes) {
        val row = startOverRow ?: return@LaunchedEffect
        startOverRow = null
        rowsFocus.startOver(row)
        if (zone == NextZone.ROWS) focusRequests++
    }

    fun goToStart() {
        moreOpen = false
        zone = if (slide != null) NextZone.HERO else NextZone.ROWS
        rows.firstOrNull()?.let { rowsFocus.moveTo(it.key) }
        focusRequests++
    }

    fun goToBar() {
        barFocus.reset()
        zone = NextZone.BAR
        focusRequests++
    }

    val atStart by rememberUpdatedState(zone == NextZone.HERO || (slide == null && zone == NextZone.ROWS && rowsFocus.rowIndex(rows) == 0))
    val onHomeButton by rememberUpdatedState { if (atStart) goToBar() else goToStart() }
    LaunchedEffect(recentRequests) {
        recentRequests.collect { if (!overlayOpenNow) onHomeButton() }
    }
    BackHandler(enabled = !atStart && !overlayOpen && !moreOpen && ready) { goToStart() }

    var optionsKey by remember(profile?.id) { mutableStateOf<String?>(null) }
    val optionsItem = optionsKey?.let { key -> shelf?.firstOrNull { it.itemKey == key } }
    val noteStarted = remember(rowsFocus) { { startOverRow = rowsFocus.row } }
    val openShelfItem = remember(viewModel, media, noteStarted) {
        { item: ShelfItem -> viewModel.open(item, resumeHere = { media?.resume(it) }, onStarted = noteStarted) }
    }
    if (optionsItem != null && !pickerOpen && !overlayOpen) {
        RecentOptions(
            title = NextEntry.Recent(optionsItem, null).title,
            entry = optionsItem,
            onDismiss = { optionsKey = null },
            onOpen = { openShelfItem(optionsItem) },
            onResume = { viewModel.playPlex(it, noteStarted) },
            onDetails = viewModel::details,
            onRemove = { viewModel.dismiss(optionsItem) },
        )
    } else if (optionsKey != null) {
        LaunchedEffect(optionsKey) { optionsKey = null }
    }

    fun openOver(name: String, event: ShellEvent) {
        overlayOpener = barFocus.requester(name)
        onShellEvent(event)
    }
    val choose = { item: MenuItem ->
        if (item == MenuItem.POWER) openOver("more", ShellEvent.Choose(item)) else onShellEvent(ShellEvent.Choose(item))
    }
    val currentOnShellEvent by rememberUpdatedState(onShellEvent)
    val watchLive = { entry: NextEntry.Live -> live?.run { watch(entry.tile.channel, model.state.value.channels.orEmpty()) } ?: Unit }
    val currentWatchLive by rememberUpdatedState(watchLive)
    val currentLive by rememberUpdatedState(live)
    val entryActions = remember(viewModel, openShelfItem) {
        EntryActions(
            open = { entry ->
                when (entry) {
                    is NextEntry.Recent -> openShelfItem(entry.item)
                    is NextEntry.Band -> viewModel.open(entry.card)
                    is NextEntry.App -> viewModel.openApp(entry.app)
                    is NextEntry.Live -> currentWatchLive(entry)
                    NextEntry.LiveTv -> currentOnShellEvent(ShellEvent.Choose(MenuItem.LIVE_TV))
                    NextEntry.AllApps -> currentOnShellEvent(ShellEvent.Choose(MenuItem.APPS))
                }
            },
            options = { optionsKey = it.itemKey },
            remove = viewModel::dismiss,
            favorite = { currentLive?.toggleFavorite(it) },
        )
    }
    val visibleSections = LocalLayout.current.visible
    val (shownSections, moreSections) = remember(visibleSections) { barSections(visibleSections) }

    val screen = launcherScreenSize()
    val restingY = maxOf(RESTING_ROWS_Y, screen.height - ROW_PEEK)
    var homeX by remember { mutableFloatStateOf(0f) }
    var moreX by remember { mutableFloatStateOf(0f) }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { homeX = it.positionInRoot().x }
            .onMenuKey { barFocus.destination()?.requestFocusIfAttached() }
            .focusProperties { onEnter = { if (!focusHome()) cancelFocusChange() } }
            .focusGroup(),
    ) {
        LitStage(
            art = {
                when {
                    !ready -> null
                    heroShown -> slide?.art
                    else -> entryArt(rowsFocus.entry(rows), hostId.orEmpty())
                }
            },
            hero = heroShown,
            loader = sceneLoader,
            lowEffects = state.lowEffects,
        )
        if (recovery != null) {
            AppRecovery(
                issue = recovery,
                retryFocus = recoveryFocus,
                onRetry = viewModel::retryApps,
                onSettings = { onShellEvent(ShellEvent.Choose(MenuItem.SETTINGS)) },
                onOpenMenu = { onShellEvent(ShellEvent.OpenMenu) },
            )
        }
        if (ready && rows.isNotEmpty()) {
            NextRows(
                rows = rows,
                focus = rowsFocus,
                restingY = when {
                    !heroShown -> null
                    featuredRow -> screen.height
                    else -> restingY
                },
                up = { if (slide != null) heroLanding else barFocus.destination() },
                modifier = Modifier.onFocusChanged {
                    if (it.hasFocus) {
                        zone = NextZone.ROWS
                        contentReached = true
                    }
                },
            ) { entry, shape, focused, cardModifier ->
                NextEntryCard(entry, shape, focused, entryActions, imageLoader, cardModifier)
            }
        }
        if (ready && slide != null) {
            NextHero(
                slides = slides,
                current = slide,
                shown = heroShown,
                running = heroShown && !overlayOpen && !moreOpen && optionsKey == null && windowFocused,
                onFinished = { slideKey = nextSlide(slides, slide).key },
                restingY = restingY,
                onSelect = if (featuredRow) { selected -> slideKey = selected.key } else null,
                loadDetail = viewModel::featuredDetail,
                focus = heroFocus,
                above = { barFocus.destination() },
                below = { rowsFocus.destination(rows.firstOrNull()) },
                actions = HeroActions(
                    play = { shown ->
                        val channel = shown.live
                        when {
                            channel != null -> watchLive(channel)
                            shown.game != null -> tileOptions.play(shown.game)
                            else -> viewModel.playPlex(requireNotNull(shown.item)) {}
                        }
                    },
                    details = { shown ->
                        when {
                            shown.item != null -> viewModel.details(shown.item)
                            shown.live != null -> entryActions.open(NextEntry.LiveTv)
                            else -> entryActions.open(shown.entry)
                        }
                    },
                ),
                imageLoader = imageLoader,
                modifier = Modifier.onFocusChanged {
                    if (it.hasFocus) {
                        zone = NextZone.HERO
                        contentReached = true
                    }
                },
            )
        }
        NextTopBar(
            state = NextBarState(shownSections, state.weather, networkKind, remote, noticeCount, updatePending, profile, now, moreOpen),
            compact = !heroShown && zone == NextZone.ROWS,
            enabled = ready && recovery == null,
            focus = barFocus,
            below = { if (slide != null) heroFocus.primary else rowsDestination() },
            actions = NextBarActions(
                choose = choose,
                night = LocalNightRequest.current,
                more = { moreOpen = true },
                weather = { openOver("weather", ShellEvent.OpenQuickAccess(QuickTab.WEATHER)) },
                remote = { openOver("remote", ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS)) },
                update = onUpdate,
                search = { openOver("search", ShellEvent.OpenSearch) },
                notifications = { openOver("notifications", ShellEvent.OpenQuickAccess(QuickTab.NOTIFICATIONS)) },
                profiles = {
                    overlayOpener = barFocus.requester("profile")
                    onOpenProfiles()
                },
            ),
            onMorePlaced = { moreX = it },
            modifier = Modifier.onFocusChanged { if (it.hasFocus) zone = NextZone.BAR },
        )
        if (moreOpen && !overlayOpen) {
            NextMenu(
                items = moreSections,
                label = { it.nextLabel },
                onChoose = {
                    moreOpen = false
                    choose(it)
                },
                onDismiss = {
                    moreOpen = false
                    focusRequests++
                },
                modifier = Modifier.offset { IntOffset((moreX - homeX).toInt(), MENU_TOP.roundToPx()) },
            )
        }
        MessageBar(state.message, Modifier.align(Alignment.BottomEnd))
    }

    val upcoming = slide?.let { nextSlide(slides, it) }
    LaunchedEffect(upcoming?.key) { upcoming?.item?.let { viewModel.featuredDetail(it) } }
}

/** Loads the live row for as long as Home can be seen. */
@Composable
private fun rememberLiveNow(live: HomeLive, nowMs: Long): LiveNow {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(live.model, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { live.model.keepFresh() }
    }
    val state by live.model.state.collectAsStateWithLifecycle()
    val clockTime = rememberClockTime()
    return remember(state, nowMs, clockTime) { LiveNow(state.tiles(nowMs).orEmpty(), nowMs, clockTime) }
}

private fun nextSlide(slides: List<HeroSlide>, current: HeroSlide): HeroSlide =
    slides[(slides.indexOfFirst { it.key == current.key } + 1) % slides.size]
