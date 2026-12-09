package com.garulf.overwatch.shelf

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.profile.ProfileId
import java.time.Instant
import kotlinx.coroutines.test.runTest
import android.content.ActivityNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLauncherTest {
    private val app = LaunchableApp("pkg.a", "A.Main", "A", isLeanback = true)
    private val at = Instant.ofEpochMilli(1234)
    private val recorded = mutableListOf<Triple<String, String, Long>>()
    private val recorder = LaunchRecorder { profile, key, time -> recorded += Triple(profile, key, time) }

    @Test
    fun startedRecordsLaunch() = runTest {
        val launcher = AppLauncher({ true }, recorder, { at })
        assertEquals(LaunchResult.Started, launcher.launch(app, ProfileId("owner")))
        assertEquals(listOf(Triple("owner", "app:pkg.a", 1234L)), recorded)
    }

    @Test
    fun staleLaunchReturnsNotFound() = runTest {
        val launcher = AppLauncher({ false }, recorder, { at })
        assertEquals(LaunchResult.NotFound, launcher.launch(app, ProfileId("owner")))
        assertEquals(emptyList<Triple<String, String, Long>>(), recorded)
    }

    @Test
    fun recorderFailureStillReportsStarted() = runTest {
        val failing = LaunchRecorder { _, _, _ -> throw IllegalStateException("db closed") }
        val launcher = AppLauncher({ true }, failing, { at })
        assertEquals(LaunchResult.Started, launcher.launch(app, ProfileId("owner")))
    }

    @Test
    fun securityExceptionMapsToNotStarted() {
        assertFalse(startedWithoutError { throw SecurityException("not exported") })
    }

    @Test
    fun activityNotFoundMapsToNotStarted() {
        assertFalse(startedWithoutError { throw ActivityNotFoundException() })
    }

    @Test
    fun cleanStartMapsToStarted() {
        assertTrue(startedWithoutError { })
    }
}
