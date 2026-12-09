package com.garulf.overwatch.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

const val DEFAULT_MESSAGE_MS = 3_000L

class TransientMessage(private val scope: CoroutineScope, private val durationMs: Long = DEFAULT_MESSAGE_MS) {
    private val current = MutableStateFlow<String?>(null)
    private var clearJob: Job? = null

    val text: StateFlow<String?> = current

    fun show(message: String) {
        clearJob?.cancel()
        current.value = message
        clearJob = scope.launch {
            delay(durationMs)
            current.value = null
        }
    }
}
