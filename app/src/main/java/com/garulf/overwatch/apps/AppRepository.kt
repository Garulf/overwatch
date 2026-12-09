package com.garulf.overwatch.apps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "AppRepository"

class AppRepository(
    private val source: AppSource,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val cache: AppListCache = NoAppListCache,
    private val retryDelaysMs: List<Long> = listOf(1_000, 5_000, 30_000),
) {
    private val _apps = MutableStateFlow<List<LaunchableApp>?>(null)
    val apps: StateFlow<List<LaunchableApp>?> = _apps

    private var refreshJob: Job? = null

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            if (_apps.value == null) publishCached()
            queryWithRetries()?.let { fresh ->
                _apps.value = fresh
                withContext(io) { cache.write(fresh) }
            }
        }
    }

    private suspend fun publishCached() {
        val cached = withContext(io) { cache.read() } ?: return
        if (_apps.value == null) _apps.value = cached
    }

    private suspend fun queryWithRetries(): List<LaunchableApp>? {
        for (attempt in 0..retryDelaysMs.size) {
            try {
                return withContext(io) { source.query() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "App scan failed (attempt ${attempt + 1}): ${e.javaClass.simpleName}")
            }
            if (attempt < retryDelaysMs.size) delay(retryDelaysMs[attempt])
        }
        return null
    }

    fun watchPackages(context: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        context.registerReceiver(receiver, filter)
    }
}
