package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.layout.Box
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
import coil3.compose.AsyncImage
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.ui.requestFocusIfAttached

data class HiddenApp(val packageName: String, val app: LaunchableApp?) {
    val label: String get() = app?.label ?: packageName
}

@Composable
internal fun HiddenAppsList(
    hidden: List<HiddenApp>,
    imageLoader: ImageLoader,
    onUnhide: (HiddenApp) -> Unit,
) {
    val firstRow = remember { FocusRequester() }
    var refocusAfterUnhide by remember { mutableStateOf(false) }
    LaunchedEffect(hidden.size) {
        if (!refocusAfterUnhide) return@LaunchedEffect
        refocusAfterUnhide = false
        withFrameNanos {}
        if (hidden.isNotEmpty()) firstRow.requestFocusIfAttached()
    }
    SectionHeader("Hidden apps")
    if (hidden.isEmpty()) {
        InfoRow("No hidden apps", "Hide an app from its menu in Apps.")
        return
    }
    hidden.forEachIndexed { index, entry ->
        SettingRow(
            title = entry.label,
            subtitle = "Press OK to show it again",
            leading = { entry.app?.let { AppIcon(it, imageLoader) } },
            onClick = {
                refocusAfterUnhide = true
                onUnhide(entry)
            },
            modifier = if (index == 0) Modifier.focusRequester(firstRow) else Modifier,
        )
    }
}

@Composable
private fun AppIcon(app: LaunchableApp, imageLoader: ImageLoader) {
    Box(Modifier.size(28.dp)) {
        AsyncImage(
            model = app.artKey(ArtKind.ICON),
            imageLoader = imageLoader,
            contentDescription = null,
            modifier = Modifier.size(28.dp),
        )
    }
}
