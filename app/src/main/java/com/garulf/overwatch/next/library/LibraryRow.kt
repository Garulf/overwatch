package com.garulf.overwatch.next.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.section.RowDetail
import com.garulf.overwatch.next.section.SectionRow
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.ui.theme.LocalAccent

/** One title in the list view. */
@Composable
internal fun LibraryRow(entry: LibraryEntry, focused: Boolean, modifier: Modifier = Modifier) {
    val tokens = LocalNextTokens.current
    val accent = LocalAccent.current
    val columns = rowColumns(entry)
    val name = listOfNotNull(entry.title, entry.subtitle.takeIf { (entry as? LibraryEntry.Title)?.isEpisode == true }).joinToString(" · ")
    SectionRow(focused, modifier) {
        BasicText(
            name,
            style = NextType.item.copy(color = tokens.screen),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        RowDetail(columns.year, 90.dp)
        RowDetail(columns.runtime, 70.dp)
        Box(Modifier.width(56.dp), contentAlignment = Alignment.CenterEnd) {
            if (columns.watched) NextIcon(NextGlyph.CHECK, accent, size = 14.dp, description = "Watched")
            else BasicText(columns.status.orEmpty(), style = NextType.body.copy(color = accent), maxLines = 1)
        }
    }
}
