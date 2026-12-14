package com.garulf.overwatch.update

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpdateWorkerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Before fun initWorkManager() {
        runCatching { WorkManager.initialize(app, Configuration.Builder().build()) }
    }

    private fun infos(name: String): List<WorkInfo> =
        WorkManager.getInstance(app).getWorkInfosForUniqueWork(name).get()

    @Test fun schedulesOnePeriodicCheckEverySixHoursOnceConnected() {
        UpdateWorker.schedule(app)
        UpdateWorker.schedule(app)
        val info = infos("overwatch-update").single()
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertEquals(TimeUnit.HOURS.toMillis(6), info.periodicityInfo?.repeatIntervalMillis)
    }

    @Test fun checkNowQueuesOneOffUniqueWork() {
        UpdateWorker.checkNow(app)
        UpdateWorker.checkNow(app)
        val info = infos("overwatch-update-now").single()
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertEquals(null, info.periodicityInfo)
    }

    @Test fun gateRetryWaitsFifteenMinutesAndReplacesThePreviousOne() {
        UpdateWorker.retryGateLater(app)
        val first = infos("overwatch-update-gate").single()
        UpdateWorker.retryGateLater(app)
        val current = infos("overwatch-update-gate").single { it.state != WorkInfo.State.CANCELLED }
        assertNotEquals(first.id, current.id)
        assertEquals(TimeUnit.MINUTES.toMillis(15), current.initialDelayMillis)
    }
}
