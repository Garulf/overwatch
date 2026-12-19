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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "AppRepository"
private const val PACKAGE_EVENT_BUFFER = 16
private const val FIRST_SCAN_GRACE_MS = 3_000L

enum class AppDiscoveryIssue { DELAYED, FAILED }

data class PackageEvent(val packageName: String, val updated: Boolean)

class AppRepository(
    private val source: AppSource,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val cache: AppListCache = NoAppListCache,
    private val retryDelaysMs: List<Long> = listOf(1_000, 5_000, 30_000),
) {
    private val _apps = MutableStateFlow<List<LaunchableApp>?>(null)
    val apps: StateFlow<List<LaunchableApp>?> = _apps

    private val _discoveryIssue = MutableStateFlow<AppDiscoveryIssue?>(null)
    val discoveryIssue: StateFlow<AppDiscoveryIssue?> = _discoveryIssue

    private val _packageEvents = MutableSharedFlow<PackageEvent>(extraBufferCapacity = PACKAGE_EVENT_BUFFER)
    val packageEvents: SharedFlow<PackageEvent> = _packageEvents

    private var refreshJob: Job? = null

    fun refresh() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            if (_discoveryIssue.value != null) _discoveryIssue.value = AppDiscoveryIssue.DELAYED
            val slowScan = launch {
                delay(FIRST_SCAN_GRACE_MS)
                if (_apps.value == null) _discoveryIssue.value = AppDiscoveryIssue.DELAYED
            }
            try {
                if (_apps.value == null) withContext(io) { cache.read() }?.let(::publish)
                val fresh = queryWithRetries()
                if (fresh != null) {
                    publish(fresh)
                    withContext(io) { cache.write(fresh) }
                } else if (_apps.value == null) {
                    _discoveryIssue.value = AppDiscoveryIssue.FAILED
                }
            } finally {
                slowScan.cancel()
            }
        }
    }

    private fun publish(apps: List<LaunchableApp>) {
        _apps.value = apps
        _discoveryIssue.value = null
    }

    private suspend fun queryWithRetries(): List<LaunchableApp>? {
        for (attempt in 0..retryDelaysMs.size) {
            try {
                return withContext(io) { source.query() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_apps.value == null) _discoveryIssue.value = AppDiscoveryIssue.DELAYED
                Log.w(TAG, "App scan failed (attempt ${attempt + 1}): ${e.javaClass.simpleName}")
            }
            if (attempt < retryDelaysMs.size) delay(retryDelaysMs[attempt])
        }
        return null
    }

    fun onPackageChanged(action: String?, packageName: String?, replacing: Boolean, ownPackage: String) {
        refresh()
        packageEventOf(action, packageName, replacing, ownPackage)?.let(_packageEvents::tryEmit)
    }

    fun watchPackages(context: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = onPackageChanged(
                action = intent.action,
                packageName = intent.data?.schemeSpecificPart,
                replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false),
                ownPackage = context.packageName,
            )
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

private fun packageEventOf(action: String?, packageName: String?, replacing: Boolean, ownPackage: String): PackageEvent? = when {
    packageName == null || packageName == ownPackage -> null
    action == Intent.ACTION_PACKAGE_ADDED && !replacing -> PackageEvent(packageName, updated = false)
    action == Intent.ACTION_PACKAGE_REPLACED -> PackageEvent(packageName, updated = true)
    else -> null
}
