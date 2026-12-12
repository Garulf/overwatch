package com.garulf.overwatch.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

const val DEFAULT_MESSAGE_MS = 5_000L
const val TOAST_MOTION_MS = 300
const val TOAST_GAP_MS = 1_000L

class TransientMessage(private val scope: CoroutineScope, private val durationMs: Long = DEFAULT_MESSAGE_MS) {
    private val current = MutableStateFlow<String?>(null)
    private val waiting = ArrayDeque<String>()
    private var worker: Job? = null

    val text: StateFlow<String?> = current

    fun show(message: String) {
        if (message == current.value || message in waiting) return
        waiting.addLast(message)
        if (worker?.isActive != true) worker = scope.launch { drain() }
    }

    fun replace(message: String) {
        waiting.clear()
        worker?.cancel()
        waiting.addLast(message)
        worker = scope.launch { drain() }
    }

    private suspend fun drain() {
        while (waiting.isNotEmpty()) {
            current.value = waiting.removeFirst()
            delay(durationMs)
            current.value = null
            if (waiting.isNotEmpty()) delay(TOAST_MOTION_MS + TOAST_GAP_MS)
        }
    }
}
