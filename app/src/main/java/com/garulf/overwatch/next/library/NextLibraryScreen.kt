package com.garulf.overwatch.next.library

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.home.band.LocalHomeEditor
import com.garulf.overwatch.home.band.MovieView
import com.garulf.overwatch.next.section.CardLook
import com.garulf.overwatch.next.section.CardPlaces
import com.garulf.overwatch.next.section.CardSection
import com.garulf.overwatch.next.section.SectionNav
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.section.SetupState
import com.garulf.overwatch.next.section.moreRow
import com.garulf.overwatch.next.section.searchRow
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexDiscovery
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.player.playbackPreferences
import com.garulf.overwatch.plex.ui.ClientOrder
import com.garulf.overwatch.plex.ui.LibraryUiState
import com.garulf.overwatch.plex.ui.LibraryViewModel
import com.garulf.overwatch.plex.ui.OPEN_SETTINGS_LABEL
import com.garulf.overwatch.plex.ui.SIGNED_OUT_MOVIES
import com.garulf.overwatch.plex.ui.SIGNED_OUT_SHOWS
import com.garulf.overwatch.plex.ui.SIGN_IN_LABEL
import com.garulf.overwatch.plex.ui.notLinkedMessage
import com.garulf.overwatch.plex.ui.noteFor
import com.garulf.overwatch.plex.ui.pageFor
import com.garulf.overwatch.plex.ui.rememberChannelGuide
import com.garulf.overwatch.plex.ui.rememberViewerSession
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.watchlater.libraryId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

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
    val places = rememberSaveable(saver = CardPlaces.Saver) { CardPlaces() }
    val preferences = LocalContext.current.playbackPreferences()
    val listSetting = "next-list-${kind.name}"
    var asList by remember { mutableStateOf(preferences.getBoolean(listSetting, false)) }
    val nav = remember { SectionNav(section) }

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
    fun show(next: LibraryQuery, startOver: Boolean = true) {
        if (next == query) {
            nav.focusContent()
            return
        }
        if (startOver) places.at(next.view.key).startOver()
        query = next
        nav.hold()
    }

    LaunchedEffect(browser == null, state.status) {
        val external = browser == null && state.status != PlexStatus.Loading && !state.builtIn
        if (external && query.view.type !in setOf(ViewType.TITLES, ViewType.SHELF)) show(query.copy(view = LibraryView.Titles))
    }
    BackHandler(enabled = !overlayOpen && !nav.rail.open && query.view.type == ViewType.COLLECTION) {
        show(query.copy(view = LibraryView.Collections), startOver = false)
    }

    val editor = LocalHomeEditor.current
    val movieLibrary = viewer?.libraryId()?.takeIf { kind == PlexKind.MOVIE }
    val saveToHome = { name: String ->
        if (movieLibrary != null) {
            editor?.save(MovieView(movieLibrary, query.section, query.filter.name, query.order.name, query.minutes, name))
        }
    }
    val actions = RailActions(
        links = nav.links(onShellEvent),
        show = { show(it) },
        arrange = {
            if (it != asList) {
                places.at(query.view.key).rearrange()
                asList = it
                preferences.edit().putBoolean(listSetting, it).apply()
            }
            nav.hold()
        },
        save = saveToHome.takeIf { editor != null && movieLibrary != null },
    )
    val views = listOf(LibraryView.Titles) + shelves.map(LibraryView::of) +
        if (browser == null) emptyList() else listOf(LibraryView.Collections, LibraryView.Recent, LibraryView.Channels)
    val choices = RailChoices(query, views, sections, asList, byRuntime = kind == PlexKind.MOVIE)

    val open = { entry: LibraryEntry ->
        when (entry) {
            is LibraryEntry.Title -> onOpenPage(pageFor(entry.item))
            is LibraryEntry.Group -> show(query.copy(view = LibraryView.of(entry.collection)))
            is LibraryEntry.Channel -> entry.onClick()
        }
    }
    CardSection(
        section = section,
        view = latest.view(sections),
        isCurrent = { it.id == query },
        nav = nav,
        places = places,
        shell = SectionShell(overlayOpen, onShellEvent, sceneLoader),
        setup = setup,
        note = note,
        rows = if (setup == null) libraryRows(choices, actions) else listOf(searchRow(actions.links), moreRow(emptyList(), actions.links)),
        look = CardLook<LibraryEntry>(
            layout = { layoutFor(it, asList) },
            letters = { if (isAlphabetical(it.id)) sortTitles(it.entries.orEmpty()) else emptyList() },
            art = ::entryArt,
            click = { entry -> libraryClick(entry) { open(entry) } },
            card = { entry, layout, focused, modifier ->
                if (layout.shape == null) LibraryRow(entry, focused, modifier)
                else LibraryCard(entry, layout.shape, focused, imageLoader, modifier)
            },
            info = { LibraryInfo(it, details, imageLoader) },
        ),
    )
}

private fun entryArt(entry: LibraryEntry): ImageBackdrop? =
    (entry as? LibraryEntry.Title)?.let { widePath(it.item) }?.let { ImageBackdrop(PlexArt(it, PlexArtSizes.HERO)) }

private fun isAlphabetical(query: Any) = query is LibraryQuery && query.view == LibraryView.Titles && query.order == ClientOrder.TITLE
