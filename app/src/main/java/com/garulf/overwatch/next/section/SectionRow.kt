package com.garulf.overwatch.next.section

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.ui.theme.LocalAccent

private const val SEAT_OPACITY = 0.9f

/** One line of a list view, on a seat with an accent mark while it has focus. */
@Composable
internal fun SectionRow(focused: Boolean, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val seat = if (focused) LocalNextTokens.current.seat.copy(alpha = SEAT_OPACITY) else Color.Transparent
    Box(modifier.fillMaxWidth().background(seat, RoundedCornerShape(8.dp)), contentAlignment = Alignment.CenterStart) {
        if (focused) Spacer(Modifier.padding(start = 6.dp).size(3.dp, 18.dp).background(LocalAccent.current, CircleShape))
        Row(
            Modifier.fillMaxSize().padding(start = 18.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** A quieter fact in its own column of a [SectionRow]. */
@Composable
internal fun RowDetail(text: String?, width: Dp, align: TextAlign = TextAlign.End) {
    BasicText(
        text.orEmpty(),
        style = NextType.body.copy(color = LocalNextTokens.current.dim, textAlign = align),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.width(width),
    )
}
