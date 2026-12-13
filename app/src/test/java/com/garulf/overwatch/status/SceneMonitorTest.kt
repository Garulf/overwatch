package com.garulf.overwatch.status

import android.app.AppOpsManager
import android.app.Application
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SceneMonitorTest {
    @Test fun followsResumedGamesAndDiscardsForegroundOnPermissionLoss() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val usage = shadowOf(app.getSystemService(UsageStatsManager::class.java))
        val ops = shadowOf(app.getSystemService(AppOpsManager::class.java))
        fun access(mode: Int) = ops.setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName, mode)
        val game = PackageInfo().apply {
            packageName = "test.game"
            applicationInfo = ApplicationInfo().apply {
                packageName = "test.game"
                category = ApplicationInfo.CATEGORY_GAME
            }
        }
        shadowOf(app.packageManager).installPackage(game)
        val monitor = SceneMonitor(app)
        val now = System.currentTimeMillis()
        access(AppOpsManager.MODE_ALLOWED)
        usage.addEvent(game.packageName, now - 4000, UsageEvents.Event.ACTIVITY_RESUMED)
        val scene = monitor.poll()
        assertEquals(game.packageName, scene.foreground)
        assertTrue(scene.game)
        usage.addEvent(app.packageName, now - 1000, UsageEvents.Event.ACTIVITY_RESUMED)
        val home = monitor.poll()
        assertTrue(home.blocked)
        assertFalse(home.game)
        access(AppOpsManager.MODE_IGNORED)
        assertNull(monitor.poll().foreground)
    }
}
