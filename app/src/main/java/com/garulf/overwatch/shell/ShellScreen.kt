package com.garulf.overwatch.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.garulf.overwatch.next.home.LocalNightRequest
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.home.ToastBar
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.LocalPageMenu
import com.garulf.overwatch.ui.LocalToastLayer
import com.garulf.overwatch.ui.ToastLayer
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.footer.FOOTER_HEIGHT
import com.garulf.overwatch.ui.footer.Footer
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterLevel
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.footer.ProvideFooterHost
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.SteamMenuEasing
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.sound.LocalUiSounds

private const val MENU_SLIDE_MS = 300
private const val BACKDROP_FADE_MS = 300
private const val BACKDROP_ALPHA = 0.7f

/** The sections with a page of their own in the Next interface. They fill the screen and have no button hints. */
private val nextSections = setOf(Section.HOME, Section.MOVIES, Section.TV_SHOWS, Section.SETTINGS)

private fun ShellState.fillsScreen(): Boolean = when (pages.lastOrNull()) {
    null -> section in nextSections
    is Page.Details, is Page.Show, is Page.Season -> true
    is Page.Game, is Page.AndroidGame -> false
}

@Composable
fun ShellScreen(
    viewModel: ShellViewModel,
    home: @Composable (overlayOpen: Boolean) -> Unit,
    apps: @Composable (overlayOpen: Boolean) -> Unit,
    settings: @Composable (onOpenMenu: () -> Unit) -> Unit,
    quickAccess: @Composable (QuickTab) -> Unit,
    search: @Composable () -> Unit,
    power: @Composable () -> Unit,
    page: @Composable (Page) -> Unit = {},
    library: @Composable (kind: PlexKind, overlayOpen: Boolean) -> Unit = { _, _ -> },
    games: @Composable (overlayOpen: Boolean) -> Unit = {},
    youtube: @Composable (overlayOpen: Boolean) -> Unit = {},
    household: @Composable (overlayOpen: Boolean) -> Unit = {},
    cameras: @Composable (overlayOpen: Boolean) -> Unit = {},
    pickerOpen: Boolean = false,
    settingsBadge: Boolean = false,
    nightDialog: (@Composable (item: MenuItem, onDismiss: () -> Unit) -> Unit)? = null,
    tileOptions: @Composable () -> Unit = {},
    menuPreview: @Composable (MenuItem) -> Unit = {},
    noticeToast: @Composable BoxScope.(screenToastShowing: Boolean) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val menuOpen = state.overlay == Overlay.Menu
    var night by remember(menuOpen, pickerOpen) { mutableStateOf<MenuItem?>(null) }
    val lowEffects by viewModel.lowEffects.collectAsStateWithLifecycle()
    val overlayOpen = state.overlay != null || pickerOpen
    val topPage = state.pages.lastOrNull()
    var pageOpener by remember(topPage) { mutableStateOf<FocusRequester?>(null) }
    val immersive = interfaceStyle() == InterfaceStyle.NEXT && state.fillsScreen()
    val contentFocus = remember { FocusRequester() }
    val overlayFocus = remember { FocusRequester() }
    val stateHolder = rememberSaveableStateHolder()
    val searchOwner = if (state.overlay == Overlay.Search || state.searchRoot != null) {
        val owner = remember { StoreOwner() }
        DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
        owner
    } else null
    val openMenu = { viewModel.dispatch(ShellEvent.OpenMenu) }
    val backdropAlpha by animateFloatAsState(
        targetValue = if (state.overlay.hasBackdrop()) BACKDROP_ALPHA else 0f,
        animationSpec = tween(BACKDROP_FADE_MS, easing = SteamMenuEasing),
        label = "menuBackdrop",
    )

    val toasts = remember { ToastLayer() }

    val sounds = LocalUiSounds.current
    LaunchedEffect(viewModel, sounds) {
        viewModel.changes.collect { change -> shellSound(change)?.let(sounds::play) }
    }

    val savedPageKeys = remember { HashSet<String>() }
    LaunchedEffect(state.pages, state.searchOrigin) {
        val open = state.pages.mapIndexed { index, page -> "$index:$page" }.toMutableSet()
        state.searchOrigin.mapIndexedTo(open) { index, page -> "$index:$page" }
        (savedPageKeys - open).forEach(stateHolder::removeState)
        savedPageKeys.clear()
        savedPageKeys.addAll(open)
    }

    LaunchedEffect(overlayOpen, state.section, topPage) {
        if (overlayOpen) return@LaunchedEffect
        if (pageOpener?.requestFocusIfAttached() != true) contentFocus.requestFocusIfAttached()
        pageOpener = null
    }

    LaunchedEffect(state.overlay) {
        if (state.overlay.hasOwnFocusContainer()) {
            withFrameNanos {}
            overlayFocus.requestFocusIfAttached()
        }
    }

    ProvideFooterHost {
        Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) {
            CompositionLocalProvider(LocalToastLayer provides toasts) {
                FooterScreenHints(emptyList()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(bottom = if (immersive) 0.dp else FOOTER_HEIGHT)
                            .focusRequester(contentFocus)
                            .focusProperties { onEnter = { if (overlayOpen) cancelFocusChange() } }
                            .focusGroup(),
                    ) {
                        val pageKeys = state.pages.mapIndexed { index, page -> "$index:$page" }
                        if (topPage == null) {
                            stateHolder.SaveableStateProvider(state.section.name) {
                                CompositionLocalProvider(
                                    LocalLowEffects provides lowEffects,
                                    LocalNightRequest provides if (nightDialog == null || pickerOpen) null else ({ night = it }),
                                ) {
                                    SectionContent(state.section, overlayOpen, openMenu, home, apps, settings, library, games, youtube, household, cameras)
                                }
                            }
                        } else {
                            stateHolder.SaveableStateProvider(pageKeys.last()) {
                                CompositionLocalProvider(LocalPageMenu provides { opener ->
                                    pageOpener = opener
                                    openMenu()
                                }) { page(topPage) }
                            }
                        }
                    }
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = backdropAlpha
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .background(Color.Black),
            )
            CompositionLocalProvider(LocalLowEffects provides lowEffects) {
                if (state.overlay != null) {
                    BackHandler(enabled = !pickerOpen) { viewModel.dispatch(ShellEvent.Back) }
                }
                AnimatedVisibility(
                    visible = menuOpen,
                    enter = slideInHorizontally(tween(MENU_SLIDE_MS, easing = SteamMenuEasing)) { -it },
                    exit = slideOutHorizontally(tween(MENU_SLIDE_MS, easing = SteamMenuEasing)) { -it },
                    modifier = Modifier.align(Alignment.CenterStart),
                ) {
                    FooterScreenHints(Overlay.Menu.footerHints(), FooterLevel.Overlay) {
                        SideMenu(
                            current = state.section.toMenuItem(),
                            active = menuOpen,
                            preview = menuPreview,
                            onChoose = { viewModel.dispatch(ShellEvent.Choose(it)) },
                            onClose = { viewModel.dispatch(ShellEvent.Back) },
                            settingsBadge = settingsBadge,
                            onNight = if (nightDialog != null && menuOpen && !pickerOpen) ({ night = it }) else null,
                            movieNight = state.movieNight,
                        )
                    }
                }
                if (state.overlay.hasOwnFocusContainer()) {
                    Box(Modifier.fillMaxSize().focusRequester(overlayFocus).focusGroup()) {
                        when (val overlay = state.overlay) {
                            is Overlay.QuickAccess -> quickAccess(overlay.tab)
                            Overlay.Search -> CompositionLocalProvider(LocalViewModelStoreOwner provides checkNotNull(searchOwner)) {
                                FooterScreenHints(emptyList(), FooterLevel.Overlay) { search() }
                            }
                            Overlay.PowerMenu -> power()
                            Overlay.Menu, null -> Unit
                        }
                    }
                }
            }
            state.overlay?.takeIf { it.hasOwnFocusContainer() && it != Overlay.Search }?.let {
                val plain = it == Overlay.PowerMenu && interfaceStyle() == InterfaceStyle.NEXT
                FooterScreenHints(if (plain) emptyList() else it.footerHints(), FooterLevel.Overlay)
            }
            CompositionLocalProvider(LocalLowEffects provides lowEffects) { tileOptions() }
            night?.let { item ->
                LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { night = null }
                CompositionLocalProvider(LocalLowEffects provides lowEffects) {
                    nightDialog?.invoke(item) { night = null }
                }
            }
            Footer(Modifier.align(Alignment.BottomCenter))
            ToastBar(toasts.message, toasts.modifier)
            if (!state.movieNight) noticeToast(toasts.message != null)
        }
    }
}

internal fun Overlay.footerHints(): List<FooterHint> = when (this) {
    Overlay.Menu -> listOf(FooterHint.back("Close"))
    Overlay.PowerMenu -> listOf(FooterHint.back("Cancel"))
    is Overlay.QuickAccess, Overlay.Search -> emptyList()
}

private fun Overlay?.hasBackdrop() = this == Overlay.Menu || this == Overlay.PowerMenu || this is Overlay.QuickAccess

private fun Overlay?.hasOwnFocusContainer() = this != null && this != Overlay.Menu

@Composable
private fun SectionContent(
    section: Section,
    overlayOpen: Boolean,
    openMenu: () -> Unit,
    home: @Composable (overlayOpen: Boolean) -> Unit,
    apps: @Composable (overlayOpen: Boolean) -> Unit,
    settings: @Composable (onOpenMenu: () -> Unit) -> Unit,
    library: @Composable (kind: PlexKind, overlayOpen: Boolean) -> Unit,
    games: @Composable (overlayOpen: Boolean) -> Unit,
    youtube: @Composable (overlayOpen: Boolean) -> Unit,
    household: @Composable (overlayOpen: Boolean) -> Unit,
    cameras: @Composable (overlayOpen: Boolean) -> Unit,
) {
    when (section) {
        Section.HOME -> home(overlayOpen)
        Section.APPS -> apps(overlayOpen)
        Section.SETTINGS -> settings(openMenu)
        Section.GAMES -> games(overlayOpen)
        Section.MOVIES -> library(PlexKind.MOVIE, overlayOpen)
        Section.TV_SHOWS -> library(PlexKind.SHOW, overlayOpen)
        Section.YOUTUBE -> youtube(overlayOpen)
        Section.HOUSEHOLD -> household(overlayOpen)
        Section.CAMERAS -> cameras(overlayOpen)
    }
}
