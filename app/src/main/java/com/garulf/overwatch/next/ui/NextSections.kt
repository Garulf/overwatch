package com.garulf.overwatch.next.ui

import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.shell.MenuItem

internal val MenuItem.nextLabel: String get() = if (this == MenuItem.TV_SHOWS) "TV shows" else label

internal val MenuItem.glyph: NextGlyph
    get() = when (this) {
        MenuItem.HOME, MenuItem.APPS -> NextGlyph.ALL_APPS
        MenuItem.GAMES -> NextGlyph.GAMES
        MenuItem.MOVIES -> NextGlyph.MOVIES
        MenuItem.TV_SHOWS -> NextGlyph.TV_SHOWS
        MenuItem.YOUTUBE -> NextGlyph.YOUTUBE
        MenuItem.LIVE_TV -> NextGlyph.LIVE_TV
        MenuItem.MUSIC -> NextGlyph.MUSIC
        MenuItem.CAMERAS -> NextGlyph.CAMERAS
        MenuItem.HOUSEHOLD -> NextGlyph.HOUSEHOLD
        MenuItem.SETTINGS, MenuItem.POWER -> NextGlyph.SETTINGS
    }

private val unlisted = setOf(MenuItem.HOME, MenuItem.SETTINGS, MenuItem.POWER)

/**
 * The rail's section rows. The mark stands for Home, and Settings and Power are under "More".
 * It always lists the [current] page, even one hidden from the menu, so there is a row to come back to.
 */
internal fun railSections(visible: List<MenuItem>, current: MenuItem, onChoose: (MenuItem) -> Unit): List<RailRow> =
    (visible + current).distinct().filter { it !in unlisted }.map { item ->
        RailRow(key = item.name, glyph = item.glyph, label = item.nextLabel, current = item == current, onClick = { onChoose(item) })
    }
