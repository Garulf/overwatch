package com.garulf.overwatch

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppContainerBackgroundWorkTest {
    private val app = ApplicationProvider.getApplicationContext<OverwatchApp>()

    @Test fun schedulingWorkersWithoutWorkManagerThrowsNothing() {
        app.container.scheduleWorkers()
    }

    @Test fun aWorkerThatCannotBeScheduledDoesNotStopTheRest() {
        val scheduled = mutableListOf<String>()
        val notInitialized: (Context) -> Unit = { throw IllegalStateException("WorkManager is not initialized") }

        scheduleEach(app, listOf({ scheduled += "first" }, notInitialized, { scheduled += "last" }))

        assertEquals(listOf("first", "last"), scheduled)
    }
}
