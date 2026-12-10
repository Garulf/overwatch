package com.garulf.overwatch.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import com.garulf.overwatch.profile.ProfileId

private class LastSeen(var profile: ProfileId)

/** Calls [onChanged] after a composition in which [active] differs from the profile it last saw; never on the first. */
@Composable
internal fun ProfileChangeEffect(active: ProfileId, onChanged: () -> Unit) {
    val lastSeen = remember { LastSeen(active) }
    SideEffect {
        if (lastSeen.profile != active) {
            lastSeen.profile = active
            onChanged()
        }
    }
}
