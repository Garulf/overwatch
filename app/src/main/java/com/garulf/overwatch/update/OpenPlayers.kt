package com.garulf.overwatch.update

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.atomic.AtomicInteger

class OpenPlayers(private val onAllClosed: () -> Unit) : DefaultLifecycleObserver {
    private val started = AtomicInteger()

    val any: Boolean get() = started.get() > 0

    override fun onStart(owner: LifecycleOwner) {
        started.incrementAndGet()
    }

    override fun onStop(owner: LifecycleOwner) {
        if (started.updateAndGet { (it - 1).coerceAtLeast(0) } == 0) onAllClosed()
    }
}
