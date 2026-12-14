package com.garulf.overwatch.update.ui

import androidx.compose.runtime.Composable
import com.garulf.overwatch.BuildConfig
import com.garulf.overwatch.settings.ui.InfoRow
import com.garulf.overwatch.settings.ui.SectionHeader

@Composable
internal fun SystemPane(updates: UpdateActions) {
    SectionHeader("Updates", first = true)
    InfoRow("Installed version", value = BuildConfig.VERSION_NAME)
}
