package com.garulf.overwatch.next.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.search.SEARCH_PLACEHOLDER
import com.garulf.overwatch.search.searchFieldKeys
import com.garulf.overwatch.ui.theme.LocalAccent

internal const val CLEAR_SEARCH = "Clear search"
private val FIELD_WIDTH = 480.dp
private val FIELD_HEIGHT = 44.dp

@Composable
internal fun NextSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onEnterResults: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalNextTokens.current
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused) tokens.room else tokens.screen
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = NextType.row.copy(color = ink),
        cursorBrush = SolidColor(ink),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onEnterResults() }, onDone = { onEnterResults() }),
        modifier = modifier
            .width(FIELD_WIDTH)
            .height(FIELD_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .searchFieldKeys(onDown = onEnterResults)
            .background(if (focused) LocalAccent.current else tokens.seat, CircleShape),
        decorationBox = { text ->
            Row(
                Modifier.fillMaxSize().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NextIcon(NextGlyph.SEARCH, if (focused) tokens.room else tokens.dim, size = 20.dp)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        BasicText(
                            SEARCH_PLACEHOLDER,
                            style = NextType.item.copy(color = if (focused) tokens.room else tokens.dim),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    text()
                }
            }
        },
    )
}

@Composable
internal fun ClearSearchButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = LocalNextTokens.current
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .size(FIELD_HEIGHT)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) LocalAccent.current else tokens.seat, CircleShape)
            .semantics { contentDescription = CLEAR_SEARCH }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        NextIcon(NextGlyph.CLOSE, if (focused) tokens.room else tokens.dim)
    }
}
