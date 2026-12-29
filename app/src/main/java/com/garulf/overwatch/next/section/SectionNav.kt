package com.garulf.overwatch.next.section

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.NextRailFocus
import com.garulf.overwatch.next.ui.RailOption
import com.garulf.overwatch.next.ui.RailRow
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.ui.requestFocusIfAttached

/** Where focus is in a section: on its rail, on a card, or on the empty spot that waits for one. */
internal class SectionNav(private val section: MenuItem) {
    val cards = CardFocus()
    val rail = NextRailFocus()

    /** The card focus belongs on, or null while there is none to put it on. */
    var target: () -> CardEntry? = { null }
    var backToRail by mutableStateOf(false)

    fun focusContent(): Boolean = cards.request(target())

    fun focusRail(): Boolean = rail.request(section.name)

    fun focusHere(): Boolean = if (backToRail) focusRail() else focusContent()

    /** Parks focus until the cards that were asked for arrive. */
    fun hold() {
        cards.anchor.requestFocusIfAttached()
    }

    fun links(onEvent: (ShellEvent) -> Unit): RailLinks {
        val openOver = { event: ShellEvent ->
            backToRail = true
            onEvent(event)
        }
        return RailLinks(
            search = { openOver(ShellEvent.OpenSearch) },
            settings = { onEvent(ShellEvent.Choose(MenuItem.SETTINGS)) },
            power = { openOver(ShellEvent.Choose(MenuItem.POWER)) },
        )
    }
}

/** The rail rows every section has. */
internal class RailLinks(val search: () -> Unit, val settings: () -> Unit, val power: () -> Unit)

internal fun searchRow(links: RailLinks) = RailRow("search", NextGlyph.SEARCH, "Search", onClick = links.search)

internal fun moreRow(options: List<RailOption>, links: RailLinks) = RailRow(
    "more", NextGlyph.MORE, "More",
    options = options + RailOption("Settings", onChoose = links.settings) + RailOption("Power", onChoose = links.power),
)
