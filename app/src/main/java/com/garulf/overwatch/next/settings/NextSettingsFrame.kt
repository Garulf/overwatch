package com.garulf.overwatch.next.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.stage.LitStage
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextTheme
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.NextClock
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.ui.LocalLowEffects

private const val ASIDE_ALPHA = 0.5f
private const val LIGHT_ASIDE_ALPHA = 0.75f
private val HEADER_TOP = 32.dp
private val HEADER_HEIGHT = 40.dp
private val CONTENT_TOP = 100.dp
private val CONTENT_BOTTOM = 24.dp
private val CATEGORIES_WIDTH = 200.dp
private val COLUMN_GAP = 40.dp
private val ROWS_END = 56.dp

/** The room behind Settings, lit by the accent colour alone. */
@Composable
internal fun NextSettingsBackdrop(loader: NextSceneLoader) {
    NextTheme { LitStage(art = { null }, hero = false, loader = loader, lowEffects = LocalLowEffects.current) }
}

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
        Spacer(Modifier.weight(1f))
        if (person != null) {
            BasicText(person, style = NextType.meta.copy(color = tokens.dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        NextClock(now)
    }
}

@Composable
internal fun NextCategoryHeading(label: String, first: Boolean) {
    BasicText(
        label,
        style = NextType.meta.copy(color = LocalNextTokens.current.dim),
        modifier = Modifier.padding(start = 16.dp, top = if (first) 0.dp else 12.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** A category's name. The open one keeps its surface while focus is elsewhere. [modifier] brings its focus and clicks. */
@Composable
internal fun NextCategoryItem(label: String, focused: Boolean, selected: Boolean, modifier: Modifier = Modifier) {
    val tokens = LocalNextTokens.current
    Box(
        modifier.fillMaxWidth().nextRowSurface(lit = focused || selected, bar = focused).padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(
            label,
            style = NextType.action.copy(color = if (focused || selected) tokens.screen else tokens.dim),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
