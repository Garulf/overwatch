package com.garulf.overwatch.games.play

import android.app.Application
import org.robolectric.annotation.Config
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class GameIntentsTest {
    private class CapturingContext(base: Context, private val failure: RuntimeException? = null) : ContextWrapper(base) {
        val started = mutableListOf<Intent>()
        override fun startActivity(intent: Intent) {
            failure?.let { throw it }
            started += intent
        }
    }

    private val app = LaunchIntent.MoonlightApp("11111111-2222-3333-4444-555555555555", "testhost", "7", "Portal 2")

    @Test
    fun trampolineIntentPinned() {
        val context = CapturingContext(RuntimeEnvironment.getApplication())
        assertTrue(AndroidGameIntentStarter(context).start(app))
        val intent = context.started.single()
        assertEquals("com.limelight", intent.component?.packageName)
        assertEquals("com.limelight.ShortcutTrampoline", intent.component?.className)
        assertEquals("11111111-2222-3333-4444-555555555555", intent.getStringExtra("UUID"))
        assertEquals("testhost", intent.getStringExtra("Name"))
        assertEquals("7", intent.getStringExtra("AppId"))
        assertEquals("Portal 2", intent.getStringExtra("AppName"))
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun securityExceptionIsNotStarted() {
        val context = CapturingContext(RuntimeEnvironment.getApplication(), SecurityException("not exported"))
        assertFalse(AndroidGameIntentStarter(context).start(app))
    }

    @Test
    fun uninstalledLauncherAppsAreNotStarted() {
        val context = CapturingContext(RuntimeEnvironment.getApplication())
        val starter = AndroidGameIntentStarter(context)
        assertFalse(starter.start(LaunchIntent.SteamLink))
        assertFalse(starter.start(LaunchIntent.MoonlightHome))
        assertTrue(context.started.isEmpty())
    }

    @Test
    fun packageCheckSeesInstalledPackages() {
        val check = AndroidPackageCheck(RuntimeEnvironment.getApplication())
        assertTrue(check.installed(RuntimeEnvironment.getApplication().packageName))
        assertFalse(check.installed("com.limelight"))
    }
}
