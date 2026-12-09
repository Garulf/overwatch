package com.garulf.overwatch.shelf

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.profile.ProfileId
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
}
