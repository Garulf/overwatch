package com.garulf.overwatch.shell

enum class MenuItem(val label: String) {
    HOME("Home"),
    GAMES("Games"),
    MOVIES("Movies"),
    TV_SHOWS("TV Shows"),
    LIVE_TV("Live TV"),
    YOUTUBE("YouTube"),
    MUSIC("Music"),
    CAMERAS("Cameras"),
    APPS("Apps"),
    HOUSEHOLD("Household"),
    SETTINGS("Settings"),
    POWER("Power"),
}

enum class Section { HOME, GAMES, MOVIES, TV_SHOWS, LIVE_TV, YOUTUBE, MUSIC, CAMERAS, APPS, HOUSEHOLD, SETTINGS }

enum class QuickTab { NOTIFICATIONS, QUICK_SETTINGS, WEATHER, HOME_ASSISTANT }

sealed interface Overlay {
    data object Menu : Overlay
    data class QuickAccess(val tab: QuickTab) : Overlay
    data object Search : Overlay
    data object PowerMenu : Overlay
}

sealed interface Page {
    data class Details(val ratingKey: String) : Page
    data class Show(val ratingKey: String) : Page
    data class Season(val ratingKey: String) : Page
    data class Game(val key: String) : Page
    data class AndroidGame(val packageName: String) : Page
}

data class ShellState(
    val section: Section = Section.HOME,
    val overlay: Overlay? = null,
    val pages: List<Page> = emptyList(),
    val searchRoot: Page? = null,
    val searchOrigin: List<Page> = emptyList(),
    val movieNight: Boolean = false,
)

sealed interface ShellEvent {
    data object OpenMenu : ShellEvent
    data object Back : ShellEvent
    data object HomeIntent : ShellEvent
    data class Choose(val item: MenuItem) : ShellEvent
    data class OpenQuickAccess(val tab: QuickTab) : ShellEvent
    data object OpenSearch : ShellEvent
    data class OpenPage(val page: Page) : ShellEvent
    data object ProfileSwitched : ShellEvent
    data object StartMovieNight : ShellEvent
    data object EndMovieNight : ShellEvent
}

fun MenuItem.toSection(): Section? = when (this) {
    MenuItem.HOME -> Section.HOME
    MenuItem.GAMES -> Section.GAMES
    MenuItem.MOVIES -> Section.MOVIES
    MenuItem.TV_SHOWS -> Section.TV_SHOWS
    MenuItem.YOUTUBE -> Section.YOUTUBE
    MenuItem.LIVE_TV -> Section.LIVE_TV
    MenuItem.MUSIC -> Section.MUSIC
    MenuItem.CAMERAS -> Section.CAMERAS
    MenuItem.APPS -> Section.APPS
    MenuItem.HOUSEHOLD -> Section.HOUSEHOLD
    MenuItem.SETTINGS -> Section.SETTINGS
    MenuItem.POWER -> null
}

fun Section.toMenuItem(): MenuItem = when (this) {
    Section.HOME -> MenuItem.HOME
    Section.GAMES -> MenuItem.GAMES
    Section.MOVIES -> MenuItem.MOVIES
    Section.TV_SHOWS -> MenuItem.TV_SHOWS
    Section.YOUTUBE -> MenuItem.YOUTUBE
    Section.LIVE_TV -> MenuItem.LIVE_TV
    Section.MUSIC -> MenuItem.MUSIC
    Section.CAMERAS -> MenuItem.CAMERAS
    Section.APPS -> MenuItem.APPS
    Section.HOUSEHOLD -> MenuItem.HOUSEHOLD
    Section.SETTINGS -> MenuItem.SETTINGS
}

const val PAGE_STACK_CAP = 8

/** Opening a page already in the stack goes back to it, so equal pages never share one store twice. */
private fun pushPage(pages: List<Page>, page: Page): List<Page> {
    val existing = pages.indexOf(page)
    if (existing >= 0) return pages.take(existing + 1)
    return (pages + page).takeLast(PAGE_STACK_CAP)
}

fun reduce(state: ShellState, event: ShellEvent): ShellState = when (event) {
    ShellEvent.OpenMenu -> state.copy(overlay = Overlay.Menu)
    ShellEvent.OpenSearch -> state.copy(overlay = Overlay.Search, searchRoot = null, searchOrigin = emptyList())
    is ShellEvent.OpenQuickAccess -> state.copy(overlay = Overlay.QuickAccess(event.tab))
    is ShellEvent.OpenPage -> {
        if (state.overlay == Overlay.Search) {
            state.copy(overlay = null, pages = listOf(event.page), searchRoot = event.page, searchOrigin = state.pages)
        } else {
            val pages = pushPage(state.pages, event.page)
            val root = state.searchRoot?.takeIf { it in pages }
            state.copy(overlay = null, pages = pages, searchRoot = root, searchOrigin = if (root == null) emptyList() else state.searchOrigin)
        }
    }
    ShellEvent.HomeIntent -> ShellState()
    ShellEvent.ProfileSwitched -> ShellState()
    ShellEvent.StartMovieNight -> ShellState(section = Section.MOVIES, movieNight = true)
    ShellEvent.EndMovieNight -> state.copy(overlay = null, movieNight = false)
    ShellEvent.Back -> when {
        state.overlay != null -> state.copy(overlay = null)
        state.searchRoot != null && state.pages.lastOrNull() == state.searchRoot ->
            state.copy(overlay = Overlay.Search, pages = state.searchOrigin, searchRoot = null, searchOrigin = emptyList())
        state.pages.isNotEmpty() -> state.copy(pages = state.pages.dropLast(1))
        state.section != Section.HOME -> ShellState()
        else -> state
    }
    is ShellEvent.Choose -> {
        val section = event.item.toSection()
        if (section == null) state.copy(overlay = Overlay.PowerMenu)
        else ShellState(section = section, movieNight = state.movieNight && section == Section.MOVIES)
    }
}

/** Home pressed while the main page is already showing, which moves the selection back to the most recent tile. */
fun ShellChange.returnsToRecent(): Boolean = event == ShellEvent.HomeIntent && before == ShellState()
