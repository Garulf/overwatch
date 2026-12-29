package com.garulf.overwatch.next.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.ui.modal.MENU_CHECK_TAG
import com.garulf.overwatch.ui.modal.MenuActionStyle
import com.garulf.overwatch.ui.modal.MenuCheck
import com.garulf.overwatch.ui.theme.LocalAccent

private const val DISABLED_ALPHA = 0.4f

@Composable
internal fun Modifier.nextPanel(): Modifier =
    background(LocalNextTokens.current.seat, RoundedCornerShape(14.dp)).padding(8.dp)

@Composable
internal fun NextMenuTitle(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    BasicText(
        text,
        style = NextType.row.copy(color = LocalNextTokens.current.screen, textAlign = TextAlign.Center),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
internal fun NextMenuDivider() {
    Spacer(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).height(1.dp).background(LocalNextTokens.current.line),
    )
}

/** One line of a shared menu, drawn as the rail's and the More menu's lines are. [modifier] brings its focus and clicks. */
@Composable
internal fun NextMenuRow(
    label: String,
    tag: String?,
    focused: Boolean,
    current: Boolean,
    enabled: Boolean,
    check: MenuCheck,
    style: MenuActionStyle,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalNextTokens.current
    val accent = LocalAccent.current
    val lit = focused || current
    Box(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clip(RoundedCornerShape(6.dp))
            .background(if (lit) tokens.line else Color.Transparent),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (focused) Spacer(Modifier.width(3.dp).fillMaxHeight().background(accent))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                label,
                style = NextType.action.copy(color = if (lit) tokens.screen else tokens.dim),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (tag == null) Modifier.weight(1f) else Modifier,
            )
            if (tag != null) {
                BasicText(
                    tag,
                    style = NextType.meta.copy(color = tokens.dim, textAlign = TextAlign.End),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            if (check == MenuCheck.CHECKED) NextIcon(NextGlyph.CHECK, accent, Modifier.testTag(MENU_CHECK_TAG), size = 13.dp)
            if (style == MenuActionStyle.SUBMENU) NextIcon(NextGlyph.CARET_RIGHT, tokens.dim, size = 12.dp)
        }
    }
}
