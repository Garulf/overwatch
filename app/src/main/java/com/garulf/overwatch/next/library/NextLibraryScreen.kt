package com.garulf.overwatch.next.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.home.band.LocalHomeEditor
import com.garulf.overwatch.home.band.LocalLayout
import com.garulf.overwatch.home.band.MovieView
import com.garulf.overwatch.next.stage.LitStage
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.NextRail
import com.garulf.overwatch.next.ui.NextRailFocus
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.next.ui.nextLabel
import com.garulf.overwatch.next.ui.railSections
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexDiscovery
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.player.playbackPreferences
import com.garulf.overwatch.plex.ui.LibraryUiState
import com.garulf.overwatch.plex.ui.LibraryViewModel
import com.garulf.overwatch.plex.ui.OPEN_SETTINGS_LABEL
import com.garulf.overwatch.plex.ui.SIGNED_OUT_MOVIES
import com.garulf.overwatch.plex.ui.SIGNED_OUT_SHOWS
import com.garulf.overwatch.plex.ui.SIGN_IN_LABEL
import com.garulf.overwatch.plex.ui.noteFor
import com.garulf.overwatch.plex.ui.notLinkedMessage
import com.garulf.overwatch.plex.ui.pageFor
import com.garulf.overwatch.plex.ui.rememberChannelGuide
import com.garulf.overwatch.plex.ui.rememberViewerSession
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.watchlater.libraryId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

private const val FOCUS_ATTEMPTS = 20
private val INFO_X = 643.dp
private val INFO_Y = 88.dp

private class Discovery(val found: PlexDiscovery?, val finished: Boolean)

@Composable
fun NextLibraryScreen(
    kind: PlexKind,
    viewModel: LibraryViewModel,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    overlayOpen: Boolean,
    onShellEvent: (ShellEvent) -> Unit,
    onOpenPage: (Page) -> Unit,
    onSignIn: () -> Unit,
    onOpenSettings: () -> Unit,
    worker: CoroutineDispatcher = Dispatchers.Default,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.onOpen() }
    val browser = viewModel.browser?.takeIf { state.builtIn }
    val session = browser?.let { rememberViewerSession(it) }
    val viewer = session?.viewer
    val unlinked = session != null && viewer == null && state.status != PlexStatus.Loading
    val setup = when {
        state.status == PlexStatus.SignedOut ->
            SetupState(if (kind == PlexKind.SHOW) SIGNED_OUT_SHOWS else SIGNED_OUT_MOVIES, SIGN_IN_LABEL, onSignIn)
        state.status == PlexStatus.NotLinked || unlinked ->
            SetupState(notLinkedMessage(state.profileName), OPEN_SETTINGS_LABEL, onOpenSettings)
        else -> null
    }
    val details = remember(viewModel) { DetailSource(viewModel::knownDetail, viewModel::detail) }
    NextScreen {
        LibraryContent(
            kind = kind,
            state = if (browser != null && viewer == null) state.copy(items = null, continueItems = emptyList()) else state,
            browser = browser.takeIf { viewer != null },
            viewer = viewer,
            setup = setup,
            details = details,
            imageLoader = imageLoader,
            sceneLoader = sceneLoader,
            overlayOpen = overlayOpen,
            onShellEvent = onShellEvent,
            onOpenPage = onOpenPage,
            worker = worker,
        )
    }
}

@Composable
private fun LibraryContent(
    kind: PlexKind,
    state: LibraryUiState,
    browser: PlexBrowser?,
    viewer: PlexViewer?,
    setup: SetupState?,
    details: DetailSource,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    overlayOpen: Boolean,
    onShellEvent: (ShellEvent) -> Unit,
    onOpenPage: (Page) -> Unit,
    worker: CoroutineDispatcher,
) {
    val section = if (kind == PlexKind.SHOW) MenuItem.TV_SHOWS else MenuItem.MOVIES
    val discovery by produceState(Discovery(null, finished = false), browser, viewer) {
        value = Discovery(null, finished = browser == null)
        if (browser != null && viewer != null) value = Discovery(browser.discover(viewer), finished = true)
    }
    val shelves = remember(state.continueItems, discovery) { libraryShelves(state, discovery.found) }
    val sections = discovery.found?.sections.orEmpty()

    var query by rememberSaveable(stateSaver = LibraryQuery.Saver) { mutableStateOf(LibraryQuery()) }
    val places = rememberSaveable(saver = LibraryPlaces.Saver) { LibraryPlaces() }
    val preferences = LocalContext.current.playbackPreferences()
    val listSetting = "next-list-${kind.name}"
    var asList by remember { mutableStateOf(preferences.getBoolean(listSetting, false)) }
    val focus = remember { LibraryFocus() }
    val rail = remember { NextRailFocus() }
    var backToRail by remember { mutableStateOf(false) }
    val overlayOpenNow by rememberUpdatedState(overlayOpen)

    var note = noteFor(state.status, hasCache = !state.items.isNullOrEmpty())
    val latest = when (query.view.type) {
        ViewType.TITLES -> rememberTitlesPage(state, query, worker)
        ViewType.SHELF -> rememberShelfPage(shelves, !discovery.finished, query)
        else -> if (browser == null || viewer == null) {
            LibraryPage(query, null, "Loading…")
        } else when (query.view.type) {
            ViewType.COLLECTIONS -> rememberCollectionsPage(browser, viewer, query)
            ViewType.COLLECTION -> rememberCollectionPage(browser, viewer, query)
            ViewType.RECENT -> rememberRecentPage(browser, query)
            else -> {
                val guide = rememberChannelGuide(browser, viewer)
                note = guide.note ?: note
                rememberChannelsPage(guide, state.items.orEmpty(), query)
            }
        }
    }
    var page by remember { mutableStateOf(latest) }
    LaunchedEffect(latest) {
        if (focus.card?.let(latest::has) == false) focus.anchor.requestFocusIfAttached()
        page = latest
    }
    val place = places.at(page.query.view)
    val current = page.query == query

    fun focusContent(): Boolean = focus.request(if (current) place.entryIn(page.entries) else null)

    fun focusHere(): Boolean =
        if (backToRail) rail.request(section.name) else focusContent()

    fun show(next: LibraryQuery, startOver: Boolean = true) {
        if (next == query) {
            focusContent()
            return
        }
        if (startOver) places.at(next.view).startOver()
        query = next
        focus.anchor.requestFocusIfAttached()
    }

    fun openFromRail(event: ShellEvent) {
        backToRail = true
        onShellEvent(event)
    }

    LaunchedEffect(focus.waiting, current, page.entries, place.grid, overlayOpen) {
        val entries = page.entries
        if (!focus.waiting || !current || overlayOpen || entries.isNullOrEmpty()) return@LaunchedEffect
        val target = place.indexIn(entries)
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (focus.requestCard(entries[target])) return@LaunchedEffect
            if (place.grid.layoutInfo.visibleItemsInfo.none { it.index == target }) place.grid.scrollToItem(target)
        }
    }
    LaunchedEffect(setup != null) {
        withFrameNanos {}
        if (!overlayOpenNow && !rail.open) focusContent()
    }
    LaunchedEffect(overlayOpen) {
        if (overlayOpen || !backToRail) return@LaunchedEffect
        withFrameNanos {}
        rail.request(section.name)
        backToRail = false
    }
    LaunchedEffect(browser == null, state.status) {
        val external = browser == null && state.status != PlexStatus.Loading && !state.builtIn
        if (external && query.view.type !in setOf(ViewType.TITLES, ViewType.SHELF)) show(query.copy(view = LibraryView.Titles))
    }
    BackHandler(enabled = !overlayOpen && !rail.open && query.view.type == ViewType.COLLECTION) {
        show(query.copy(view = LibraryView.Collections), startOver = false)
    }

    val visible = LocalLayout.current.visible
    val leaveRail = { focusContent(); Unit }
    val choose = { item: MenuItem -> if (item == section) leaveRail() else onShellEvent(ShellEvent.Choose(item)) }
    val editor = LocalHomeEditor.current
    val movieLibrary = viewer?.libraryId()?.takeIf { kind == PlexKind.MOVIE }
    val saveToHome = { name: String ->
        if (movieLibrary != null) {
            editor?.save(MovieView(movieLibrary, query.section, query.filter.name, query.order.name, query.minutes, name))
        }
    }
    val actions = RailActions(
        search = { openFromRail(ShellEvent.OpenSearch) },
        show = { show(it) },
        arrange = {
            if (it != asList) {
                place.rearrange()
                asList = it
                preferences.edit().putBoolean(listSetting, it).apply()
            }
            focus.anchor.requestFocusIfAttached()
        },
        save = saveToHome.takeIf { editor != null && movieLibrary != null },
        settings = { onShellEvent(ShellEvent.Choose(MenuItem.SETTINGS)) },
        power = { openFromRail(ShellEvent.Choose(MenuItem.POWER)) },
    )
    val views = listOf(LibraryView.Titles) + shelves.map(LibraryView::of) +
        if (browser == null) emptyList() else listOf(LibraryView.Collections, LibraryView.Recent, LibraryView.Channels)
    val choices = RailChoices(query, views, sections, asList, byRuntime = kind == PlexKind.MOVIE)

    Box(
        Modifier
            .fillMaxSize()
            .focusProperties { onEnter = { if (!focusHere()) cancelFocusChange() } }
            .focusGroup(),
    ) {
        LitStage(art = { place.entryIn(page.entries)?.let(::entryArt) }, hero = false, loader = sceneLoader, lowEffects = LocalLowEffects.current)
        LibraryHeader(section.nextLabel, page.takeIf { setup == null }, page.query.narrowing(sections), note.takeIf { setup == null })
        if (setup != null) {
            SetupNotice(setup, focus.anchor, onLeft = { rail.request(section.name) })
        } else {
            FocusAnchor(focus, onLeft = { rail.request(section.name) })
            val entries = page.entries
            if (entries.isNullOrEmpty()) {
                PageMessage(page.message)
            } else {
                val layout = layoutFor(entries, asList)
                key(page.query, layout) {
                    LibraryGrid(
                        page = page,
                        layout = layout,
                        place = place,
                        focus = focus,
                        clicks = LibraryClicks(
                            open = { entry ->
                                when (entry) {
                                    is LibraryEntry.Title -> onOpenPage(pageFor(entry.item))
                                    is LibraryEntry.Group -> show(query.copy(view = LibraryView.of(entry.collection)))
                                    is LibraryEntry.Channel -> entry.onClick()
                                }
                            },
                            rail = { rail.request(section.name) },
                        ),
                        imageLoader = imageLoader,
                    )
                }
                FocusedInfo({ place.entryIn(entries) }, details, imageLoader)
            }
        }
        NextRail(
            sections = railSections(visible, section, choose),
            actions = if (setup == null) libraryRows(choices, actions) else listOf(searchRow(actions), moreRow(emptyList(), actions)),
            focus = rail,
            enabled = !overlayOpen,
            onHome = { onShellEvent(ShellEvent.Choose(MenuItem.HOME)) },
            onLeave = leaveRail,
        )
    }
}

private fun entryArt(entry: LibraryEntry): ImageBackdrop? =
    (entry as? LibraryEntry.Title)?.let { widePath(it.item) }?.let { ImageBackdrop(PlexArt(it, PlexArtSizes.HERO)) }

/** Reads the focused card here, so moving between cards leaves the rest of the page alone. */
@Composable
private fun FocusedInfo(entry: () -> LibraryEntry?, details: DetailSource, imageLoader: ImageLoader) {
    entry()?.let { LibraryInfo(it, details, imageLoader, Modifier.offset(INFO_X, INFO_Y)) }
}
