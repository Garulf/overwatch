package com.garulf.overwatch.next.section

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.NextClock
import com.garulf.overwatch.next.ui.NextPill
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.theme.LocalAccent
import kotlinx.coroutines.delay

internal const val SECTION_SETUP_TAG = "next-section-setup"

private const val MESSAGE_DELAY_MS = 300L
private val CONTENT_Y = 88.dp
private val MESSAGE_WIDTH = 640.dp

/** What a section needs before it has anything to show. */
internal class SetupState(val message: String, val action: String, val onAction: () -> Unit)

/** The page's name, what part of it is showing and how much there is, with the clock on the right. */
@Composable
internal fun SectionHeader(name: String, view: SectionView<*>?, note: String?) {
    val tokens = LocalNextTokens.current
    val now by rememberMinuteTick()
    Row(
        Modifier.offset(y = 24.dp).fillMaxWidth().height(48.dp).padding(start = CONTENT_X, end = SAFE_X),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(name, style = NextType.page.copy(color = tokens.screen), maxLines = 1)
        if (view != null) {
            HeaderDetail(view.title, NextType.action.copy(color = tokens.dim))
            view.narrowing.forEach { HeaderDetail(it, NextType.action.copy(color = LocalAccent.current)) }
            view.count?.let { HeaderDetail(it, NextType.body.copy(color = tokens.dim)) }
        }
        Spacer(Modifier.weight(1f))
        if (note != null) BasicText(note, style = NextType.meta.copy(color = tokens.dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
        NextClock(now)
    }
}

@Composable
private fun HeaderDetail(text: String, style: TextStyle) {
    BasicText(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp).widthIn(max = 220.dp))
}

/** An empty spot that holds focus until there is a card to give it to. */
@Composable
internal fun FocusAnchor(focus: CardFocus, onLeft: () -> Unit) {
    DisposableEffect(focus) { onDispose { focus.waiting = false } }
    Spacer(
        Modifier
            .offset(CONTENT_X, CONTENT_Y)
            .size(1.dp)
            .focusRequester(focus.anchor)
            .focusProperties {
                up = FocusRequester.Cancel
                down = FocusRequester.Cancel
                right = FocusRequester.Cancel
            }
            .onFocusChanged { focus.waiting = it.isFocused }
            .onPreviewKeyEvent { consumeLeft(it, onLeft) }
            .focusable(),
    )
}

/** Says why there are no cards. It waits a moment, so a quick load never flashes it. */
@Composable
internal fun PageMessage(text: String) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(MESSAGE_DELAY_MS)
        shown = true
    }
    if (shown) {
        BasicText(text, style = NextType.item.copy(color = LocalNextTokens.current.dim), modifier = Modifier.offset(CONTENT_X, CONTENT_Y).widthIn(max = MESSAGE_WIDTH))
    }
}

@Composable
internal fun SetupNotice(state: SetupState, requester: FocusRequester, onLeft: () -> Unit) {
    Column(Modifier.offset(CONTENT_X, CONTENT_Y), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        BasicText(state.message, style = NextType.item.copy(color = LocalNextTokens.current.screen), modifier = Modifier.widthIn(max = MESSAGE_WIDTH))
        NextPill(
            state.action,
            onClick = state.onAction,
            modifier = Modifier
                .testTag(SECTION_SETUP_TAG)
                .focusRequester(requester)
                .focusProperties {
                    up = FocusRequester.Cancel
                    down = FocusRequester.Cancel
                    right = FocusRequester.Cancel
                }
                .onPreviewKeyEvent { consumeLeft(it, onLeft) },
        )
    }
}
