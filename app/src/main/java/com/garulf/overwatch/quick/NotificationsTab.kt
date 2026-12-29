package com.garulf.overwatch.quick

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.notify.Notice
import com.garulf.overwatch.notify.isNewAt
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.NoticeIcon
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.relativeTime
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalInk
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.time.Instant
import java.time.ZoneId

const val NEW_DOT_TAG = "notice-new-dot"

private val RowMinHeight = 52.5.dp
private val RowPadding = 7.5.dp
private val IconSize = 33.dp
private val TextMargin = 9.dp
private val DividerHeight = 0.75.dp
private val DividerInset = 7.5.dp
private val DotSize = 4.5.dp
private val DotTop = 6.dp
private val DotEnd = 7.5.dp
private val TitleText = 12.sp
private val TimestampText = 10.5.sp

@Composable
fun NotificationsTab(
    notices: List<Notice>,
    now: Long,
    onOpen: (Notice) -> Unit,
    modifier: Modifier = Modifier,
    onEmptied: () -> Unit = {},
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    var removedWhileFocused by remember { mutableStateOf<String?>(null) }
    var shownKeys by remember { mutableStateOf(notices.map { it.key }) }
    val currentKeys by rememberUpdatedState(notices.mapTo(HashSet()) { it.key })

    LaunchedEffect(notices) {
        val keys = notices.map { it.key }
        val lostKey = listOfNotNull(focusedKey, removedWhileFocused).firstOrNull { it !in keys }
        removedWhileFocused = null
        val lostIndex = lostKey?.let(shownKeys::indexOf) ?: -1
        shownKeys = keys
        requesters.keys.retainAll(keys.toSet())
        if (lostIndex < 0) return@LaunchedEffect
        focusedKey = null
        withFrameNanos {}
        if (keys.isEmpty()) onEmptied()
        else requesters[keys[lostIndex.coerceAtMost(keys.lastIndex)]]?.requestFocusIfAttached()
    }

    if (notices.isEmpty()) {
        EmptyState()
        return
    }
    val focusedIndex = notices.indexOfFirst { it.key == focusedKey }
    LazyColumn(modifier.fillMaxSize().focusGroup()) {
        itemsIndexed(notices, key = { _, notice -> notice.key }) { index, notice ->
            NoticeRow(
                notice = notice,
                timestamp = relativeTime(Instant.ofEpochMilli(notice.postedAt), Instant.ofEpochMilli(now), zone),
                isNew = notice.isNewAt(now),
                divider = index < notices.lastIndex && index != focusedIndex && index + 1 != focusedIndex,
                onFocused = { focused ->
                    when {
                        focused -> focusedKey = notice.key
                        focusedKey != notice.key -> Unit
                        notice.key in currentKeys -> focusedKey = null
                        else -> removedWhileFocused = notice.key
                    }
                },
                onClick = { onOpen(notice) },
                modifier = Modifier.focusRequester(requesters.getOrPut(notice.key) { FocusRequester() }),
            )
        }
    }
}

@Composable
private fun EmptyState() {
    Text(
        "No new notifications",
        color = LocalInk.current.idle,
        fontSize = QuickRowText,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 30.dp),
    )
}

@Composable
private fun NoticeRow(
    notice: Notice,
    timestamp: String,
    isNew: Boolean,
    divider: Boolean,
    onFocused: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxWidth()
            .onFocusChanged {
                focused = it.isFocused
                onFocused(it.isFocused)
            }
            .quickRowFocus(focused, flash = OverwatchColors.Segment, settle = OverwatchColors.MenuRaised)
            .then(if (divider && interfaceStyle() != InterfaceStyle.NEXT) Modifier.dividerBelow() else Modifier)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = RowMinHeight).padding(RowPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NoticeIcon(notice, Modifier.size(IconSize))
            Column(Modifier.weight(1f).padding(start = TextMargin)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        notice.title,
                        color = LocalInk.current.text,
                        fontSize = TitleText,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        timestamp,
                        color = if (focused) LocalInk.current.icon else LocalInk.current.timestamp,
                        fontSize = TimestampText,
                        lineHeight = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 6.dp, end = DotSize + 3.dp),
                    )
                }
                notice.body?.let { body ->
                    Text(
                        body,
                        color = LocalInk.current.idle,
                        fontSize = TitleText,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (isNew) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = DotTop, end = DotEnd)
                    .size(DotSize)
                    .background(OverwatchColors.NewDot, CircleShape)
                    .testTag(NEW_DOT_TAG),
            )
        }
    }
}

private fun Modifier.dividerBelow(): Modifier = drawBehind {
    val inset = DividerInset.toPx()
    val line = DividerHeight.toPx()
    drawRect(OverwatchColors.Segment, topLeft = Offset(inset, size.height - line), size = Size(size.width - 2 * inset, line))
}
