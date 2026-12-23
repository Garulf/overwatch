package com.garulf.overwatch.update

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.updateAndGet

class OpenPlayers(
    private val onFirstOpened: () -> Unit,
    private val onAllClosed: () -> Unit,
) : DefaultLifecycleObserver {
    private val started = MutableStateFlow(0)
    val count: StateFlow<Int> get() = started

    val any: Boolean get() = started.value > 0

    override fun onStart(owner: LifecycleOwner) {
        if (started.updateAndGet { it + 1 } == 1) onFirstOpened()
    }

    override fun onStop(owner: LifecycleOwner) {
        if (started.updateAndGet { (it - 1).coerceAtLeast(0) } == 0) onAllClosed()
    }
}
