package com.garulf.overwatch.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

const val DEFAULT_MESSAGE_MS = 5_000L
const val TOAST_MOTION_MS = 300
const val TOAST_GAP_MS = 1_000L
private const val PAUSE_CHECK_MS = 250L

/**
 * Shows one item at a time for [durationMs], with a motion-plus-gap pause between items. An item
 * equal to the one showing (by [sameAs]) is dropped; one equal to a waiting item takes its place.
 * While [ready] says false, the next item waits and the showing item's time stands still.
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
        if (current.value?.let { sameAs(it, item) } == true) return
        val waitingIndex = waiting.indexOfFirst { sameAs(it, item) }
        if (waitingIndex >= 0) {
            waiting[waitingIndex] = item
            return
        }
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
            visibleFor(durationMs)
            current.value = null
            if (waiting.isNotEmpty()) delay(TOAST_MOTION_MS + TOAST_GAP_MS)
        }
    }

    private suspend fun visibleFor(durationMs: Long) {
        val gate = ready ?: return delay(durationMs)
        coroutineScope {
            val visible = gate.stateIn(this)
            var left = durationMs
            while (left > 0) {
                visible.first { it }
                val slice = minOf(left, PAUSE_CHECK_MS)
                delay(slice)
                if (visible.value) left -= slice
            }
            coroutineContext.cancelChildren()
        }
    }
}

class TransientMessage(scope: CoroutineScope, durationMs: Long = DEFAULT_MESSAGE_MS) {
    private val queue = TransientQueue<String>(scope, durationMs)

    val text: StateFlow<String?> = queue.shown

    fun show(message: String) = queue.show(message)

    fun replace(message: String) = queue.replace(message)
}
