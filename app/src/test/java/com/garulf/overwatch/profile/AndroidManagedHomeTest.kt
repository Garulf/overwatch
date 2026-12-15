package com.garulf.overwatch.profile

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.UserManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.MainActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AndroidManagedHomeTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val home = AndroidManagedHome(app)

    @Test fun ordinarySetupDoesNotCompleteTvSetup() {
        Settings.Secure.putInt(app.contentResolver, "user_setup_complete", 1)
        assertTrue(home.userSetupComplete)
        assertFalse(home.setupComplete)
        Settings.Secure.putInt(app.contentResolver, "tv_user_setup_complete", 1)
        assertTrue(home.setupComplete)
    }

    @Test fun detectsGoogleTvSetupOnTheSystemImage() {
        assertFalse(home.hasTvSetup)
        installSetup(ApplicationInfo.FLAG_SYSTEM)
        assertTrue(home.hasTvSetup)
    }

    @Test fun ignoresUserInstalledAppWithTheSamePackageName() {
        installSetup(0)
        assertFalse(home.hasTvSetup)
    }

    @Test fun ignoresSetupRemovedForThisUser() {
        installSetup(ApplicationInfo.FLAG_SYSTEM)
        val setup = shadowOf(app.packageManager).getInternalMutablePackageInfo("com.google.android.tungsten.setupwraith")
        requireNotNull(setup.applicationInfo).flags = ApplicationInfo.FLAG_SYSTEM
        assertFalse(home.hasTvSetup)
    }

    @Test fun repairsAnAlreadyHiddenSystemAppInAnUnlockedBackgroundUser() = runTest {
        installSetup(ApplicationInfo.FLAG_SYSTEM)
        val policy = requireNotNull(app.getSystemService(DevicePolicyManager::class.java))
        shadowOf(policy).setProfileOwner(ComponentName(app, ProfileAdmin::class.java))
        val users = shadowOf(requireNotNull(app.getSystemService(UserManager::class.java)))
        users.setUserUnlocked(true)
        users.setUserForeground(false)
        Settings.Secure.putInt(app.contentResolver, "user_setup_complete", 1)
        home.hideSetup()
        assertTrue(home.hasTvSetup)
        launch {
            delay(200)
            assertFalse(home.setupHidden)
            Settings.Secure.putInt(app.contentResolver, "tv_user_setup_complete", 1)
        }
        assertTrue(home.prepareHome())
        assertTrue(home.setupHidden)
    }

    @Test fun homeMustResolveToTheLauncherActivity() {
        assertTrue(home.resolvesToOverwatch())
        app.packageManager.setComponentEnabledSetting(
            ComponentName(app, MainActivity::class.java),
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
        assertFalse(home.resolvesToOverwatch())
    }

    private fun installSetup(flags: Int) {
        val pkg = "com.google.android.tungsten.setupwraith"
        val setup = PackageInfo().apply {
            packageName = pkg
            applicationInfo = ApplicationInfo().apply {
                packageName = pkg
                this.flags = flags
            }
        }
        shadowOf(app.packageManager).installPackage(setup)
    }
}
