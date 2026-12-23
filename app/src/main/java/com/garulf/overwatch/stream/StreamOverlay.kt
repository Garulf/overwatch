package com.garulf.overwatch.stream

import android.view.View
import androidx.compose.runtime.mutableStateOf
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** False while only the video shows. A visible overlay is blended over every refresh, even an empty one. */
internal fun overlayNeeded(phase: StreamPhase, menuOpen: Boolean, showStats: Boolean, poorConnection: Boolean): Boolean =
    phase != StreamPhase.Streaming || menuOpen || showStats || poorConnection

/** Keeps its place and its composition while hidden, so it can take focus as soon as it is back. */
internal fun View.showOverlay(needed: Boolean) {
    visibility = if (needed) View.VISIBLE else View.INVISIBLE
}

/** Compose state that also reports each change at once. */
internal class ReportedState<T>(initial: T, private val onChange: () -> Unit) : ReadWriteProperty<Any?, T> {
    private val state = mutableStateOf(initial)

    override fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value

    override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
        state.value = value
        onChange()
    }
}
