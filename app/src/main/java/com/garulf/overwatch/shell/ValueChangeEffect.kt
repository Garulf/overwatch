package com.garulf.overwatch.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember

private class LastSeen<T>(var value: T)

/** Calls [onChanged] after a composition in which [value] differs from the one it last saw; never on the first. */
@Composable
internal fun <T> ValueChangeEffect(value: T, onChanged: () -> Unit) {
    val lastSeen = remember { LastSeen(value) }
    SideEffect {
        if (lastSeen.value != value) {
            lastSeen.value = value
            onChanged()
        }
    }
}
