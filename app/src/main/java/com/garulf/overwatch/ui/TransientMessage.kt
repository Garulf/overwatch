package com.garulf.overwatch.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

const val DEFAULT_MESSAGE_MS = 5_000L
const val TOAST_MOTION_MS = 300
const val TOAST_GAP_MS = 1_000L

/**
 * Shows one item at a time for [durationMs], with a motion-plus-gap pause between items. An item
 * equal to the one showing or waiting (by [sameAs]) is dropped. While [ready] says false, the next
 * item waits.
 */
class TransientQueue<T : Any>(
    private val scope: CoroutineScope,
    private val durationMs: Long = DEFAULT_MESSAGE_MS,
    private val ready: Flow<Boolean>? = null,
    private val sameAs: (T, T) -> Boolean = { a, b -> a == b },
) {
    private val current = MutableStateFlow<T?>(null)
    private val waiting = ArrayDeque<T>()
    private var worker: Job? = null

    val shown: StateFlow<T?> = current

    fun show(item: T) {
        if (current.value?.let { sameAs(it, item) } == true || waiting.any { sameAs(it, item) }) return
        waiting.addLast(item)
        if (worker?.isActive != true) worker = scope.launch { drain() }
    }

    fun replace(item: T) {
        waiting.clear()
        worker?.cancel()
        waiting.addLast(item)
        worker = scope.launch { drain() }
    }

    private suspend fun drain() {
        while (waiting.isNotEmpty()) {
            ready?.first { it }
            current.value = waiting.removeFirst()
            delay(durationMs)
            current.value = null
            if (waiting.isNotEmpty()) delay(TOAST_MOTION_MS + TOAST_GAP_MS)
        }
    }
}

class TransientMessage(scope: CoroutineScope, durationMs: Long = DEFAULT_MESSAGE_MS) {
    private val queue = TransientQueue<String>(scope, durationMs)

    val text: StateFlow<String?> = queue.shown

    fun show(message: String) = queue.show(message)

    fun replace(message: String) = queue.replace(message)
}
