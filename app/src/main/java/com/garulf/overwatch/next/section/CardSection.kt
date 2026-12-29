package com.garulf.overwatch.next.section

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.BackdropSource
import com.garulf.overwatch.home.band.LocalLayout
import com.garulf.overwatch.next.stage.LitStage
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.NextRail
import com.garulf.overwatch.next.ui.RailRow
import com.garulf.overwatch.next.ui.nextLabel
import com.garulf.overwatch.next.ui.onMenuKey
import com.garulf.overwatch.next.ui.railSections
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.ui.LocalLowEffects

private const val FOCUS_ATTEMPTS = 20
private val INFO_X = 643.dp
private val INFO_Y = 88.dp

/** A section made of one grid of cards. [isCurrent] is false for a view that is about to be replaced by the one just chosen. */
@Composable
internal fun <E : CardEntry> CardSection(
    section: MenuItem,
    view: SectionView<E>,
    isCurrent: (SectionView<E>) -> Boolean,
    nav: SectionNav,
    places: CardPlaces,
    shell: SectionShell,
    setup: SetupState?,
    note: String?,
    rows: List<RailRow>,
    look: CardLook<E>,
) {
    var shown by remember { mutableStateOf(view) }
    LaunchedEffect(view) {
        if (nav.cards.card?.let(view::has) == false) nav.hold()
        shown = view
    }
    val place = places.at(shown.place)
    val current = isCurrent(shown)
    val focusedEntry = { place.entryIn(shown.entries) }
    SideEffect { nav.target = { if (current) focusedEntry() else null } }
    PlaceWaitingFocus(nav.cards, shown.entries, place, ready = current && !shell.overlayOpen)
    val overlayOpen by rememberUpdatedState(shell.overlayOpen)
    LaunchedEffect(setup != null) {
        withFrameNanos {}
        if (!overlayOpen && !nav.rail.open) nav.focusContent()
    }

    SectionFrame(section, nav, shell, rows, art = { focusedEntry()?.let(look.art) }) {
        SectionHeader(section.nextLabel, shown.takeIf { setup == null }, note.takeIf { setup == null })
        if (setup != null) {
            SetupNotice(setup, nav.cards.anchor, onLeft = { nav.focusRail() })
            return@SectionFrame
        }
        FocusAnchor(nav.cards, onLeft = { nav.focusRail() })
        val entries = shown.entries
        if (entries.isNullOrEmpty()) {
            PageMessage(shown.message)
            return@SectionFrame
        }
        val layout = look.layout(entries)
        key(shown.id, layout) {
            SectionGrid(
                entries = entries,
                layout = layout,
                letters = remember(shown) { look.letters(shown) },
                place = place,
                focus = nav.cards,
                onRail = { nav.focusRail() },
                click = look.click,
                card = { entry, focused, modifier -> look.card(entry, layout, focused, modifier) },
            )
        }
        FocusedInfo(focusedEntry, look.info)
    }
}

/** A section's lit page with the rail over its left edge. */
@Composable
internal fun SectionFrame(
    section: MenuItem,
    nav: SectionNav,
    shell: SectionShell,
    rows: List<RailRow>,
    art: () -> BackdropSource?,
    content: @Composable BoxScope.() -> Unit,
) {
    LaunchedEffect(shell.overlayOpen) {
        if (shell.overlayOpen || !nav.backToRail) return@LaunchedEffect
        withFrameNanos {}
        nav.focusRail()
        nav.backToRail = false
    }
    val leaveRail = { nav.focusContent(); Unit }
    val choose = { item: MenuItem -> if (item == section) leaveRail() else shell.onEvent(ShellEvent.Choose(item)) }
    Box(
        Modifier
            .fillMaxSize()
            .onMenuKey { if (nav.rail.open) leaveRail() else nav.focusRail() }
            .focusProperties { onEnter = { if (!nav.focusHere()) cancelFocusChange() } }
            .focusGroup(),
    ) {
        LitStage(art = art, hero = false, loader = shell.sceneLoader, lowEffects = LocalLowEffects.current)
        content()
        NextRail(
            sections = railSections(LocalLayout.current.visible, section, choose),
            actions = rows,
            focus = nav.rail,
            enabled = !shell.overlayOpen,
            onHome = { shell.onEvent(ShellEvent.Choose(MenuItem.HOME)) },
            onLeave = leaveRail,
        )
    }
}

/** Moves focus from the empty spot to the card it is waiting for, scrolling there first if it has to. */
@Composable
private fun PlaceWaitingFocus(focus: CardFocus, entries: List<CardEntry>?, place: CardPlace, ready: Boolean) {
    LaunchedEffect(focus.waiting, ready, entries, place.grid) {
        if (!focus.waiting || !ready || entries.isNullOrEmpty()) return@LaunchedEffect
        val target = place.indexIn(entries)
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (focus.requestCard(entries[target])) return@LaunchedEffect
            if (place.grid.layoutInfo.visibleItemsInfo.none { it.index == target }) place.grid.scrollToItem(target)
        }
    }
}

/** Reads the focused card here, so moving between cards leaves the rest of the page alone. */
@Composable
private fun <E : CardEntry> FocusedInfo(entry: () -> E?, info: @Composable (E) -> Unit) {
    entry()?.let { Box(Modifier.offset(INFO_X, INFO_Y)) { info(it) } }
}
