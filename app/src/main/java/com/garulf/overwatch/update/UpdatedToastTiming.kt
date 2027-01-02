package com.garulf.overwatch.update

import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first

/** A TV panel can take this long to show a picture after Android turns the screen on. */
internal const val PANEL_WAKE_MS = 8_000L

@OptIn(FlowPreview::class)
internal suspend fun awaitUncovered(covered: Flow<Boolean>) {
    covered.debounce(PANEL_WAKE_MS).first { !it }
}
