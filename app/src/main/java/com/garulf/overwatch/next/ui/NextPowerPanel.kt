package com.garulf.overwatch.next.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalTextStyle
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.ui.theme.LocalAccent

private val PANEL_WIDTH = 264.dp
private val PANEL_PADDING = 16.dp
private val TILE_WIDTH = 112.dp
private val TILE_HEIGHT = 100.dp
private val TILE_LABEL_HEIGHT = 34.dp

/** A titled panel in the middle of the screen, over whatever asked for it. */
@Composable
internal fun NextCentredPanel(title: String, note: String?, content: @Composable () -> Unit) {
    val tokens = LocalNextTokens.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(PANEL_WIDTH).background(tokens.seat, RoundedCornerShape(14.dp)).padding(PANEL_PADDING),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(title, style = NextType.row.copy(color = tokens.screen))
            if (note != null) {
                BasicText(
                    note,
                    style = NextType.meta.copy(color = tokens.dim, textAlign = TextAlign.Center),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            CompositionLocalProvider(LocalTextStyle provides NextType.typeface) {
                Box(Modifier.padding(top = 14.dp)) { content() }
            }
        }
    }
}

@Composable
internal fun NextTiles(tiles: @Composable () -> Unit) {
    Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { tiles() }
}

@Composable
internal fun NextTile(glyph: NextGlyph, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = LocalNextTokens.current
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) tokens.room else tokens.screen
    Column(
        modifier
            .size(TILE_WIDTH, TILE_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) LocalAccent.current else tokens.room, RoundedCornerShape(12.dp))
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NextIcon(glyph, ink, Modifier.padding(top = 18.dp), size = 20.dp, filled = focused)
        Box(Modifier.padding(top = 8.dp).height(TILE_LABEL_HEIGHT), contentAlignment = Alignment.Center) {
            BasicText(
                label,
                style = NextType.action.copy(color = ink, textAlign = TextAlign.Center),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
