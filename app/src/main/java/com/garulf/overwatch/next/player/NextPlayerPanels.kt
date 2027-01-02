package com.garulf.overwatch.next.player

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.NextPill

private val PANEL_WIDTH = 260.dp
private val PANEL_MAX_HEIGHT = 340.dp
private val PANEL_SHAPE = RoundedCornerShape(14.dp)

/** A titled list over the corner of the video, where the More menu opens. */
@Composable
internal fun NextPlayerPanels(content: @Composable RowScope.() -> Unit) {
    Box(Modifier.fillMaxSize().padding(end = SAFE_X, bottom = PLAYER_PANEL_BOTTOM), contentAlignment = Alignment.BottomEnd) {
        Row(Modifier.background(LocalNextTokens.current.seat, PANEL_SHAPE), content = content)
    }
}

@Composable
internal fun NextPlayerColumn(title: String, rows: @Composable ColumnScope.() -> Unit) {
    val tokens = LocalNextTokens.current
    Column(Modifier.width(PANEL_WIDTH).padding(8.dp)) {
        BasicText(
            title,
            style = NextType.row.copy(color = tokens.screen),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
        Column(Modifier.heightIn(max = PANEL_MAX_HEIGHT).verticalScroll(rememberScrollState()).focusGroup(), content = rows)
    }
}

@Composable
internal fun NextPlayerError(message: String, retry: () -> Unit, external: () -> Unit, exit: () -> Unit, focus: FocusRequester) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        BasicText(message, style = NextType.row.copy(color = LocalNextTokens.current.screen))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NextPill("Try again", retry, Modifier.focusRequester(focus))
            NextPill("Open in Plex app", external)
            NextPill("Back", exit)
        }
    }
}
