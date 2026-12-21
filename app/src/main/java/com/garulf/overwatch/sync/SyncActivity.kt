package com.garulf.overwatch.sync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class SyncActivity(private val scope: CoroutineScope) {
    private val pending = MutableStateFlow(0)
    val visible = pending.map { it > 0 }.stateIn(scope, SharingStarted.Eagerly, false)

    suspend fun <T> track(block: suspend () -> T): T {
        pending.update { it + 1 }
        try {
            return block()
        } finally {
            // Queuing a send can take less than a frame. Keep bursts visible as one continuous sync.
            scope.launch {
                delay(1_000)
                pending.update { it - 1 }
            }
        }
    }
}
