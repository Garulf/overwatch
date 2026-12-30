package com.garulf.overwatch.next.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.theme.accent
import com.garulf.overwatch.next.ui.NextClock
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.icon
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.LocalAccent

private const val ASIDE_ALPHA = 0.8f
private const val LIGHT_ASIDE_ALPHA = 0.85f
private val HEADER_TOP = 24.dp
private val HEADER_HEIGHT = 40.dp
private val CONTENT_TOP = 80.dp
private val CONTENT_BOTTOM = 20.dp
private val CATEGORIES_WIDTH = 200.dp
private val COLUMN_GAP = 40.dp
private val ROWS_END = 56.dp
private val GROUP_GAP = 6.dp
private val HEADING_GAP = 4.dp

/** Categories down the left and the open one's rows beside them. The categories step back while focus is in the rows. */
@Composable
internal fun NextSettingsFrame(
    category: String,
    person: String?,
    inRows: Boolean,
    categories: @Composable () -> Unit,
    rows: @Composable () -> Unit,
) {
    val aside = if (LocalNextTokens.current.light) LIGHT_ASIDE_ALPHA else ASIDE_ALPHA
    val alpha by animateFloatAsState(if (inRows) aside else 1f, NextMotion.focus(LocalLowEffects.current), label = "categories")
    NextScreen {
        Box(Modifier.fillMaxSize().focusRestorer().focusGroup()) {
            Header(category, person)
            Row(
                Modifier.fillMaxSize().padding(start = SAFE_X, top = CONTENT_TOP, end = ROWS_END, bottom = CONTENT_BOTTOM),
                horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP),
            ) {
                Box(Modifier.width(CATEGORIES_WIDTH).fillMaxHeight().graphicsLayer { this.alpha = alpha }) { categories() }
                Box(Modifier.weight(1f).fillMaxHeight()) { rows() }
            }
        }
    }
}

@Composable
private fun Header(category: String, person: String?) {
    val tokens = LocalNextTokens.current
    val now by rememberMinuteTick()
    Row(
        Modifier.offset(y = HEADER_TOP).fillMaxWidth().height(HEADER_HEIGHT).padding(horizontal = SAFE_X),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText("Settings", style = NextType.title.copy(color = tokens.screen), maxLines = 1)
        BasicText(
            category,
            style = NextType.action.copy(color = tokens.dim),
            maxLines = 1,
            modifier = Modifier.padding(top = 12.dp).semantics { heading() },
        )
        BasicText(
            person.orEmpty(),
            style = NextType.meta.copy(color = tokens.dim, textAlign = TextAlign.End),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        NextClock(now)
    }
}

@Composable
internal fun nextCategoryListHeight(available: Dp, items: Int, groups: Int): Dp = with(LocalDensity.current) {
    val row = maxOf(24.dp, NextType.action.lineHeight.toDp() + 6.dp)
    val heading = NextType.meta.lineHeight.toDp() + HEADING_GAP
    maxOf(available, row * items + heading * groups + GROUP_GAP * (groups - 1))
}

@Composable
internal fun NextCategoryHeading(label: String, first: Boolean) {
    BasicText(
        label,
        style = NextType.meta.copy(color = LocalNextTokens.current.dim),
        modifier = Modifier.padding(start = 16.dp, top = if (first) 0.dp else GROUP_GAP, bottom = HEADING_GAP).semantics { heading() },
    )
}

/** A category's name. The open one keeps its surface while focus is elsewhere. [modifier] brings its focus and clicks. */
@Composable
internal fun NextCategoryItem(category: SettingsCategory, focused: Boolean, selected: Boolean, modifier: Modifier = Modifier) {
    val tokens = LocalNextTokens.current
    val color = if (focused || selected) tokens.screen else tokens.dim
    Row(
        modifier.fillMaxWidth().nextRowSurface(lit = focused || selected, bar = focused).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Image(
            category.icon,
            contentDescription = null,
            colorFilter = ColorFilter.tint(if (selected) tokens.accent(LocalAccent.current) else color),
            modifier = Modifier.size(15.dp),
        )
        BasicText(
            category.label,
            style = NextType.action.copy(color = color),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
