package com.garulf.overwatch.next.section

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** A view asked for from the rail that the page's state has yet to catch up with. */
internal class ViewChoice {
    private var wanted by mutableStateOf<((Any) -> Boolean)?>(null)

    fun expect(matches: (id: Any) -> Boolean) {
        wanted = matches
    }

    fun forget() {
        wanted = null
    }

    fun hasArrived(id: Any): Boolean = wanted?.invoke(id) != false
}

@Composable
internal fun rememberViewChoice(latest: Any): ViewChoice {
    val choice = remember { ViewChoice() }
    LaunchedEffect(latest) { if (choice.hasArrived(latest)) choice.forget() }
    return choice
}
