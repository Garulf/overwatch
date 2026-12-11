package com.garulf.overwatch.quick

import android.content.Intent
import androidx.compose.runtime.Composable
import com.garulf.overwatch.ui.SwitchThumb
import com.garulf.overwatch.ui.theme.OverwatchColors

@Composable
internal fun QuickSettingsTab(
    lowEffects: Boolean,
    onLowEffects: (Boolean) -> Unit,
    onLaunch: (Intent) -> Unit,
) {
    QuickSection("This device") {
        QuickRow("Wi-Fi", onClick = { onLaunch(SettingsIntents.wifi()) })
        QuickRow("Display", onClick = { onLaunch(SettingsIntents.display()) })
        QuickRow("Sound", onClick = { onLaunch(SettingsIntents.sound()) })
        QuickRow("All settings", onClick = { onLaunch(SettingsIntents.all()) })
        QuickRow("Low effects", onClick = { onLowEffects(!lowEffects) }) { SwitchThumb(lowEffects, offTrack = OverwatchColors.MenuRaised) }
    }
}
