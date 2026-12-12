package com.garulf.overwatch.quick

import android.content.Intent
import androidx.compose.runtime.Composable
import com.garulf.overwatch.ui.SwitchThumb
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.toggleSound
import com.garulf.overwatch.ui.theme.OverwatchColors

@Composable
internal fun QuickSettingsTab(
    lowEffects: Boolean,
    onLowEffects: (Boolean) -> Unit,
    onLaunch: (Intent) -> Unit,
) {
    val sounds = LocalUiSounds.current
    QuickSection("This device") {
        QuickRow("Wi-Fi", onClick = { onLaunch(SettingsIntents.wifi()) })
        QuickRow("Display", onClick = { onLaunch(SettingsIntents.display()) })
        QuickRow("Sound", onClick = { onLaunch(SettingsIntents.sound()) })
        QuickRow("All settings", onClick = { onLaunch(SettingsIntents.all()) })
        QuickRow("Low effects", onClick = {
            sounds.play(toggleSound(!lowEffects))
            onLowEffects(!lowEffects)
        }) { SwitchThumb(lowEffects, offTrack = OverwatchColors.MenuRaised) }
    }
}
