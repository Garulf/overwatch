package com.garulf.overwatch.shell

enum class MenuItem(val label: String) {
    HOME("Home"),
    GAMES("Games"),
    MOVIES("Movies"),
    TV_SHOWS("TV Shows"),
    YOUTUBE("YouTube"),
    APPS("Apps"),
    HOUSEHOLD("Household"),
    SETTINGS("Settings"),
    POWER("Power"),
}

enum class Section { HOME, GAMES, MOVIES, TV_SHOWS, YOUTUBE, APPS, HOUSEHOLD, SETTINGS }

enum class QuickTab { NOTIFICATIONS, QUICK_SETTINGS, WEATHER }

sealed interface Overlay {
    data object Menu : Overlay
    data class QuickAccess(val tab: QuickTab) : Overlay
    data object Search : Overlay
    data object PowerMenu : Overlay
}

sealed interface Page {
    data class Details(val ratingKey: String) : Page
    data class Show(val ratingKey: String) : Page
    data class Game(val key: String) : Page
}

data class ShellState(
    val section: Section = Section.HOME,
    val overlay: Overlay? = null,
    val pages: List<Page> = emptyList(),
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
}

fun MenuItem.toSection(): Section? = when (this) {
    MenuItem.HOME -> Section.HOME
    MenuItem.GAMES -> Section.GAMES
    MenuItem.MOVIES -> Section.MOVIES
    MenuItem.TV_SHOWS -> Section.TV_SHOWS
    MenuItem.YOUTUBE -> Section.YOUTUBE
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
    Section.APPS -> MenuItem.APPS
    Section.HOUSEHOLD -> MenuItem.HOUSEHOLD
    Section.SETTINGS -> MenuItem.SETTINGS
}

fun reduce(state: ShellState, event: ShellEvent): ShellState = when (event) {
    ShellEvent.OpenMenu -> state.copy(overlay = Overlay.Menu)
    ShellEvent.OpenSearch -> state.copy(overlay = Overlay.Search)
    is ShellEvent.OpenQuickAccess -> state.copy(overlay = Overlay.QuickAccess(event.tab))
    is ShellEvent.OpenPage ->
        if (state.pages.lastOrNull() == event.page) state.copy(overlay = null)
        else state.copy(overlay = null, pages = state.pages + event.page)
    ShellEvent.HomeIntent -> ShellState()
    ShellEvent.ProfileSwitched -> ShellState()
    ShellEvent.Back -> when {
        state.overlay != null -> state.copy(overlay = null)
        state.pages.isNotEmpty() -> state.copy(pages = state.pages.dropLast(1))
        state.section != Section.HOME -> state.copy(section = Section.HOME)
        else -> state
    }
    is ShellEvent.Choose -> {
        val section = event.item.toSection()
        if (section == null) state.copy(overlay = Overlay.PowerMenu)
        else ShellState(section = section, overlay = null)
    }
}
