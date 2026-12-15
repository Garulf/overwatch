package com.garulf.overwatch.update

import android.content.Context
import android.os.UserManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.garulf.overwatch.OverwatchApp
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val GATE_ONLY = "gate_only"
private const val MANUAL = "manual"

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val updates = (applicationContext as OverwatchApp).container.updates
        runUpdateWork(inputData, check = { updates.check(it) }, retryWaitingBuild = { updates.retryWaitingBuild() })
        return Result.success()
    }

    companion object {
        const val PERIODIC_NAME = "overwatch-update"
        const val NOW_NAME = "overwatch-update-now"
        const val GATE_NAME = "overwatch-update-gate"
        const val GATE_RETRY_MINUTES = 15L

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context, scope: CoroutineScope, prefs: Flow<UpdatePrefs>) {
            if (!isSystemUser(context)) return
            val manager = WorkManager.getInstance(context)
            scope.launch {
                prefs.map { it.interval }.distinctUntilChanged().collect { interval ->
                    val request = PeriodicWorkRequestBuilder<UpdateWorker>(interval.minutes, TimeUnit.MINUTES)
                        .setConstraints(online)
                        .build()
                    manager.enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
                }
            }
        }

        fun checkNow(context: Context, manual: Boolean) {
            if (!isSystemUser(context)) return
            WorkManager.getInstance(context).enqueueUniqueWork(NOW_NAME, ExistingWorkPolicy.KEEP, checkNowRequest(manual))
        }

        internal fun checkNowRequest(manual: Boolean) = OneTimeWorkRequestBuilder<UpdateWorker>()
            .setConstraints(online)
            .setInputData(Data.Builder().putBoolean(MANUAL, manual).build())
            .build()

        fun retryGateLater(context: Context) {
            if (!isSystemUser(context)) return
            val request = OneTimeWorkRequestBuilder<UpdateWorker>()
                .setInitialDelay(GATE_RETRY_MINUTES, TimeUnit.MINUTES)
                .setInputData(Data.Builder().putBoolean(GATE_ONLY, true).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(GATE_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}

internal suspend fun runUpdateWork(
    input: Data,
    check: suspend (manual: Boolean) -> Unit,
    retryWaitingBuild: suspend () -> Unit,
) {
    if (input.getBoolean(GATE_ONLY, false)) retryWaitingBuild() else check(input.getBoolean(MANUAL, false))
}

fun isSystemUser(context: Context): Boolean =
    requireNotNull(context.getSystemService(UserManager::class.java)).isSystemUser
