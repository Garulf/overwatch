package com.garulf.overwatch.update.ui

import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import androidx.compose.foundation.shape.CircleShape
import com.garulf.overwatch.BuildConfig
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.ui.SettingRow
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.LocalInk
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.update.UpdateState
import com.garulf.overwatch.update.pending
import kotlinx.coroutines.delay

private const val UP_TO_DATE_MS = 4_000L
private const val TICK_MS = 60_000L
private const val MINUTE_MS = 60_000L
private const val MINUTES_PER_HOUR = 60L
private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR
private const val DISABLED_ALPHA = 0.4f
private val ButtonMinWidth = 120.dp
private val ButtonHeight = 30.dp
private val ButtonPadding = 12.dp
private val ButtonShape = RoundedCornerShape(1.5.dp)
private val ButtonFill = Color.White.copy(alpha = 0.15f)
private val DisabledButtonFill = Color(0xFF131418)
private val WarningSize = 15.dp
internal val WarningYellow = Color(0xFFFFC82C)
private val PatchNotesHint = FooterHint(FooterButton.HoldOk, "Patch Notes")

private data class RowAction(val label: String, val run: (() -> Unit)?)

private class CheckFeedback {
    var awaiting by mutableStateOf(false)
    var showUpToDate by mutableStateOf(false)
}

@Composable
internal fun SoftwareUpdatesRow(state: UpdateState, updates: UpdateActions, clock: () -> Long) {
    val now by produceState(clock()) {
        while (true) {
            delay(TICK_MS)
            value = clock()
        }
    }
    val lastChecked = rememberLastChecked(state)
    val reopens = Settings.canDrawOverlays(LocalContext.current)
    val feedback = rememberCheckFeedback(state)
    val check = {
        feedback.awaiting = true
        updates.checkNow()
    }
    val action = rowAction(state, feedback.showUpToDate, check, updates)
    val notes = (state as? UpdateState.Available)?.release
    var notesOpen by remember { mutableStateOf(false) }
    var dismissedFailure by remember { mutableStateOf<UpdateState?>(null) }
    var refocus by remember { mutableStateOf(false) }
    val row = remember { FocusRequester() }
    LaunchedEffect(refocus) {
        if (!refocus) return@LaunchedEffect
        withFrameNanos {}
        row.requestFocusIfAttached()
        refocus = false
    }

    SettingRow(
        title = "Software Updates",
        subtitle = description(state, lastChecked, now, reopens),
        value = BuildConfig.VERSION_NAME,
        leading = { if (state.pending) WarningIcon() },
        trailing = { focused ->
            if (action == null) ApplyingBlock(state, focused, clock) else RowButton(action.label, focused, enabled = action.run != null)
        },
        modifier = Modifier.focusRequester(row).then(if (notes != null) Modifier.footerHints(PatchNotesHint) else Modifier),
        onLongClick = notes?.let { { notesOpen = true } },
        onClick = { action?.run?.invoke() },
    )
    if (notesOpen && notes != null) {
        PatchNotesDialog(notes, onClose = {
            notesOpen = false
            refocus = true
        })
    }
    if (state is UpdateState.Failed && dismissedFailure !== state) {
        UpdateErrorDialog(state.error, onDismiss = {
            dismissedFailure = state
            updates.dismissError()
            refocus = true
        })
    }
}

private fun rowAction(state: UpdateState, showUpToDate: Boolean, check: () -> Unit, updates: UpdateActions): RowAction? =
    when (state) {
        is UpdateState.UpToDate ->
            if (showUpToDate) RowAction("Up-to-date", null) else RowAction("Check For Updates", check)
        is UpdateState.Failed -> RowAction("Check For Updates", check)
        UpdateState.Checking -> RowAction("Checking", null)
        is UpdateState.Available -> RowAction("Apply", updates.apply)
        is UpdateState.Ready, is UpdateState.RestartRequired -> RowAction("Restart", updates.restartNow)
        is UpdateState.Downloading, is UpdateState.Installing -> null
    }

/** Shows "Up-to-date" for 4 s when a check started from this row finds nothing, as Steam does. */
@Composable
private fun rememberCheckFeedback(state: UpdateState): CheckFeedback {
    val feedback = remember { CheckFeedback() }
    LaunchedEffect(state) {
        if (!feedback.awaiting || state == UpdateState.Checking) return@LaunchedEffect
        feedback.awaiting = false
        if (state !is UpdateState.UpToDate) return@LaunchedEffect
        feedback.showUpToDate = true
        try {
            delay(UP_TO_DATE_MS)
        } finally {
            feedback.showUpToDate = false
        }
    }
    return feedback
}

/** Checking carries no time, so the row keeps the last one it saw. */
@Composable
private fun rememberLastChecked(state: UpdateState): Long? {
    val seen = remember { arrayOfNulls<Long>(1) }
    (state as? UpdateState.UpToDate)?.lastChecked?.let { seen[0] = it }
    return seen[0]
}

private fun description(state: UpdateState, lastChecked: Long?, now: Long, reopens: Boolean): String? = when (state) {
    is UpdateState.UpToDate ->
        if (lastChecked == null) "Up to date" else "Up to date: last checked ${checkedAgo(now - lastChecked)}"
    UpdateState.Checking -> lastChecked?.let { "Up to date: last checked ${checkedAgo(now - it)}" }
    is UpdateState.Ready, is UpdateState.RestartRequired -> if (reopens) "Overwatch will reopen" else null
    else -> null
}

internal fun checkedAgo(elapsedMs: Long): String {
    val minutes = elapsedMs.coerceAtLeast(0) / MINUTE_MS
    return when {
        minutes < 1 -> "just now"
        minutes < MINUTES_PER_HOUR -> "${count(minutes, "minute")} ago"
        minutes < MINUTES_PER_DAY -> "${count(minutes / MINUTES_PER_HOUR, "hour")} ago"
        else -> "${count(minutes / MINUTES_PER_DAY, "day")} ago"
    }
}

private fun count(n: Long, unit: String) = if (n == 1L) "1 $unit" else "$n ${unit}s"

/** Steam's settings row button; the row owns focus and the click, so it follows [rowFocused]. */
@Composable
internal fun RowButton(label: String, rowFocused: Boolean, enabled: Boolean = true) {
    val next = interfaceStyle() == InterfaceStyle.NEXT
    val ink = LocalInk.current
    val (fill, text) = when {
        next && rowFocused && enabled -> LocalAccent.current to ink.page
        next -> ink.line to ink.text
        !enabled -> DisabledButtonFill to OverwatchColors.MenuLabel
        rowFocused -> Color.White to OverwatchColors.MenuRaised
        else -> ButtonFill to OverwatchColors.MenuLabel
    }
    Box(
        Modifier
            .semantics(mergeDescendants = true) { if (!enabled) disabled() }
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .background(fill, if (next) CircleShape else ButtonShape)
            .height(ButtonHeight)
            .widthIn(min = ButtonMinWidth)
            .padding(horizontal = ButtonPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = text, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1)
    }
}

@Composable
private fun WarningIcon() {
    Image(warningIcon, contentDescription = "Update pending", modifier = Modifier.size(WarningSize))
}

private val warningIcon: ImageVector = ImageVector.Builder(
    defaultWidth = 36.dp, defaultHeight = 36.dp, viewportWidth = 36f, viewportHeight = 36f,
).apply {
    fill("M14.5 4h7l-1.2 20h-4.6zM18 26.5a3.5 3.5 0 1 1 0 7a3.5 3.5 0 0 1 0-7z", WarningYellow)
}.build()
