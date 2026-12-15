package com.garulf.overwatch.restart

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PowerManager
import android.os.UserManager
import android.view.ViewTreeObserver
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RestartActivityTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val main get() = shadowOf(Looper.getMainLooper())
    private val power get() = shadowOf(requireNotNull(app.getSystemService(PowerManager::class.java)))
    private val users get() = shadowOf(requireNotNull(app.getSystemService(UserManager::class.java)))
    private val launcher = "com.garulf.overwatch"
    private val packages get() = shadowOf(app.packageManager)
    private lateinit var controller: ActivityController<RestartActivity>
    private var dismiss: Messenger? = null

    @Before
    fun prepareUpdate() {
        power.setIsInteractive(true)
        users.setUserForeground(true)
        val key = Signature("abcd")
        packages.getInternalMutablePackageInfo(app.packageName).apply {
            signingInfo = null
            signatures = arrayOf(key)
        }
        packages.installPackage(PackageInfo().apply {
            packageName = launcher
            applicationInfo = ApplicationInfo().apply { packageName = launcher }
            longVersionCode = 42L
            signatures = arrayOf(key)
        })
        val ready = Messenger(Handler(Looper.getMainLooper()) {
            dismiss = it.replyTo
            true
        })
        val intent = Intent(app, RestartActivity::class.java)
            .putExtra("versionCode", 42)
            .putExtra("ready", ready)
        controller = Robolectric.buildActivity(RestartActivity::class.java, intent)
    }

    @After
    fun close() = controller.close()

    private fun showScreen() {
        controller.setup().windowFocusChanged(true)
        main.idleFor(100, TimeUnit.MILLISECONDS)
        assertFalse(controller.get().isFinishing)
    }

    private fun replace(name: String = launcher) {
        app.sendBroadcast(Intent(Intent.ACTION_PACKAGE_REPLACED, Uri.parse("package:$name")))
        main.idle()
    }

    @Test
    fun ignoresOtherPackagesThenOpensTheExpectedSignedLauncher() {
        showScreen()
        replace("other.app")
        assertFalse(controller.get().isFinishing)
        assertNull(shadowOf(app).nextStartedActivity)
        replace()
        assertEquals(ComponentName(launcher, "$launcher.MainActivity"), shadowOf(app).nextStartedActivity?.component)
    }

    @Test
    fun wrongVersionClosesWithoutLaunching() {
        showScreen()
        packages.getInternalMutablePackageInfo(launcher).longVersionCode = 41L
        replace()
        assertClosedWithoutLaunching()
    }

    @Test
    fun differentSignerClosesWithoutLaunching() {
        showScreen()
        packages.getInternalMutablePackageInfo(launcher).signatures = arrayOf(Signature("1234"))
        replace()
        assertClosedWithoutLaunching()
    }

    @Test
    fun leavingTheScreenPreventsTakingFocusBack() {
        showScreen()
        controller.windowFocusChanged(false)
        replace()
        assertClosedWithoutLaunching()
    }

    @Test
    fun sleepingTvStaysAsleep() {
        showScreen()
        power.setIsInteractive(false)
        replace()
        assertClosedWithoutLaunching()
    }

    @Test
    fun switchingUsersPreventsTakingFocusBack() {
        showScreen()
        users.setUserForeground(false)
        replace()
        assertClosedWithoutLaunching()
    }

    @Test
    @Config(shadows = [FrameCommits::class])
    fun launcherCanDismissTheScreenAfterAnInstallFailure() {
        showScreen()
        val view = controller.get().window.decorView
        if (view.isHardwareAccelerated) {
            assertNull(dismiss)
            Shadow.extract<FrameCommits>(view.viewTreeObserver).commit()
            main.idle()
        }
        requireNotNull(dismiss).send(Message.obtain())
        main.idle()
        assertClosedWithoutLaunching()
    }

    @Implements(ViewTreeObserver::class)
    class FrameCommits {
        private val pending = mutableListOf<Runnable>()

        @Implementation
        fun registerFrameCommitCallback(callback: Runnable) {
            pending += callback
        }

        fun commit() {
            assertTrue("Expected a frame commit callback", pending.isNotEmpty())
            pending.forEach(Runnable::run)
            pending.clear()
        }
    }

    @Test
    fun exitsIfTheInstallerNeverResponds() {
        controller.create()
        main.idleFor(61, TimeUnit.SECONDS)
        assertClosedWithoutLaunching()
    }

    private fun assertClosedWithoutLaunching() {
        assertTrue(controller.get().isFinishing)
        assertNull(shadowOf(app).nextStartedActivity)
    }
}
