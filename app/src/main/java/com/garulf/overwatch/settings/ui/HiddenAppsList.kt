package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.apps.LaunchableApp

data class HiddenApp(val packageName: String, val app: LaunchableApp?) {
    val label: String get() = app?.label ?: packageName
}

@Composable
internal fun HiddenAppsList(
    hidden: List<HiddenApp>,
    imageLoader: ImageLoader,
    onUnhide: (HiddenApp) -> Unit,
) {
    SectionHeader("Hidden apps")
    if (hidden.isEmpty()) {
        InfoRow("No hidden apps", "Hide an app from its menu in Apps.")
        return
    }
    hidden.forEach { entry ->
        SettingRow(
            title = entry.label,
            subtitle = "Press OK to show it again",
            leading = { entry.app?.let { AppIcon(it, imageLoader) } },
            onClick = { onUnhide(entry) },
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
