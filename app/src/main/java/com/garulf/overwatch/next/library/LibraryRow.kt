package com.garulf.overwatch.next.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.ui.theme.LocalAccent

private const val SEAT_OPACITY = 0.9f

/** One title in the list view. */
@Composable
internal fun LibraryRow(entry: LibraryEntry, focused: Boolean, modifier: Modifier = Modifier) {
    val tokens = LocalNextTokens.current
    val accent = LocalAccent.current
    val columns = rowColumns(entry)
    val name = listOfNotNull(entry.title, entry.subtitle.takeIf { (entry as? LibraryEntry.Title)?.isEpisode == true }).joinToString(" · ")
    Box(
        modifier
            .fillMaxWidth()
            .background(if (focused) tokens.seat.copy(alpha = SEAT_OPACITY) else Color.Transparent, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (focused) Spacer(Modifier.padding(start = 6.dp).size(3.dp, 18.dp).background(accent, CircleShape))
        Row(Modifier.fillMaxSize().padding(start = 18.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                name,
                style = NextType.item.copy(color = tokens.screen),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Detail(columns.year, 90.dp, tokens.dim)
            Detail(columns.runtime, 70.dp, tokens.dim)
            Box(Modifier.width(56.dp), contentAlignment = Alignment.CenterEnd) {
                if (columns.watched) NextIcon(NextGlyph.CHECK, accent, size = 14.dp, description = "Watched")
                else BasicText(columns.status.orEmpty(), style = NextType.body.copy(color = accent), maxLines = 1)
            }
        }
    }
}

@Composable
private fun Detail(text: String?, width: Dp, color: Color) {
    BasicText(
        text.orEmpty(),
        style = NextType.body.copy(color = color, textAlign = TextAlign.End),
        maxLines = 1,
        modifier = Modifier.width(width),
    )
}
