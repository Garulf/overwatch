package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.home.AppIcon
import com.garulf.overwatch.ui.requestFocusIfAttached

data class HiddenApp(val packageName: String, val app: LaunchableApp?) {
    val label: String get() = app?.label ?: packageName
}

@Composable
internal fun HiddenAppsList(
    hidden: List<HiddenApp>,
    imageLoader: ImageLoader,
    onUnhide: (HiddenApp) -> Unit,
    returnFocus: FocusRequester,
) {
    val anchor = Setting.HIDDEN_APPS.title
    val fromSearch = LocalSettingFocus.current?.title == anchor
    val firstRow = remember { FocusRequester() }
    var refocusAfterUnhide by remember { mutableStateOf(false) }
    LaunchedEffect(hidden.size) {
        if (!refocusAfterUnhide) return@LaunchedEffect
        refocusAfterUnhide = false
        withFrameNanos {}
        val target = if (hidden.isEmpty() && !fromSearch) returnFocus else firstRow
        target.requestFocusIfAttached()
    }
    SectionHeader(anchor)
    if (hidden.isEmpty()) {
        InfoRow(
            "No hidden apps", "Hide an app from its menu in Apps.",
            anchor = anchor, modifier = Modifier.focusRequester(firstRow),
        )
        return
    }
    hidden.forEachIndexed { index, entry ->
        SettingRow(
            title = entry.label,
            anchor = if (index == 0) anchor else null,
            subtitle = "Press OK to show it again",
            leading = { entry.app?.let { AppIcon(it, imageLoader, Modifier.size(28.dp)) } },
            onClick = {
                refocusAfterUnhide = true
                onUnhide(entry)
            },
            modifier = if (index == 0) Modifier.focusRequester(firstRow) else Modifier,
        )
    }
}
