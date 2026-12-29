package com.garulf.overwatch.next.section

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.BackdropSource
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.next.ui.nextLabel
import com.garulf.overwatch.shell.MenuItem

private val CONTENT_TOP = 74.dp

/** What a page beside the rail has to know: whether focus is spoken for, and how to give it to the rail. */
internal class RailPageScope(val focusElsewhere: Boolean, val openRail: () -> Unit, val modifier: Modifier)

/** A section that lays itself out, with the rail and header every section has. The content places its own focus. */
@Composable
internal fun RailPage(
    section: MenuItem,
    shell: SectionShell,
    art: () -> BackdropSource? = { null },
    content: @Composable RailPageScope.() -> Unit,
) {
    val nav = remember(section) { SectionNav(section) }
    val links = nav.links(shell.onEvent)
    NextScreen {
        SectionFrame(section, nav, shell, rows = listOf(searchRow(links), moreRow(emptyList(), links)), art = art) {
            SectionHeader(section.nextLabel, view = null, note = null)
            val place = Modifier.padding(start = CONTENT_X, end = SAFE_X, top = CONTENT_TOP).focusRequester(nav.cards.anchor)
            RailPageScope(shell.overlayOpen || nav.rail.open, openRail = { nav.focusRail() }, place).content()
        }
    }
}
