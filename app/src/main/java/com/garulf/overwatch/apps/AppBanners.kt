package com.garulf.overwatch.apps

import kotlin.coroutines.cancellation.CancellationException

internal class AppBanners(
    private val cached: suspend (String) -> String?,
    private val refresh: suspend (String) -> String?,
) {
    suspend fun load(label: String, display: suspend (url: String, cacheOnly: Boolean) -> Boolean) {
        if (label.isBlank()) return
        val previous = lookup(cached, label)
        val displayed = previous != null && display(previous, true)
        val current = lookup(refresh, label) ?: return
        if (!displayed || current != previous) display(current, false)
    }

    private suspend fun lookup(source: suspend (String) -> String?, label: String): String? =
        try {
            source(label)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
}
