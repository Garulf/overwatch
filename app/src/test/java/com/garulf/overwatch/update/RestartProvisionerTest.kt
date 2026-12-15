package com.garulf.overwatch.update

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.profile.ProfileAdmin
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RestartProvisionerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val packages = shadowOf(app.packageManager)
    private val installer = app.packageManager.packageInstaller
    private val provisioner = RestartProvisioner(app)

    @Before fun signLauncher() {
        packages.getInternalMutablePackageInfo(app.packageName).signingInfo = signingInfo("launcher")
    }

    @Test fun alreadyInstalledNeedsNoDeviceOwnerOrNewSession() = runTest {
        packages.installPackage(companion())
        assertTrue(provisioner.ensureInstalled())
        assertTrue(installer.allSessions.isEmpty())
    }

    @Test fun missingOnAnOrdinaryTvDoesNotAskToInstall() = runTest {
        assertFalse(provisioner.ensureInstalled())
        assertTrue(installer.allSessions.isEmpty())
    }

    @Test fun neverReplacesAnUntrustedCompanion() = runTest {
        makeDeviceOwner()
        packages.installPackage(companion(signer = "other"))
        val result = runCatching { provisioner.ensureInstalled() }
        assertTrue(result.exceptionOrNull() is SecurityException)
        assertTrue(installer.allSessions.isEmpty())
    }

    @Test fun rejectsUnexpectedPackageAndWrongSignerBeforeCreatingASession() = runTest {
        makeDeviceOwner()
        for (invalid in listOf(companion(name = "other.package"), companion(signer = "other"))) {
            val result = runCatching { provisioner.provision { copyApk(it, invalid) } }
            assertTrue(result.exceptionOrNull() is SecurityException)
        }
        assertTrue(installer.allSessions.isEmpty())
    }

    @Test fun ownerInstallsOnceAndVerifiesTheResult() = runTest {
        makeDeviceOwner()
        val result = async(start = CoroutineStart.UNDISPATCHED) { provisioner.provision { copyApk(it) } }
        packages.installPackage(companion())
        sendStatus(PackageInstaller.STATUS_SUCCESS)
        assertTrue(result.await())
        assertTrue(provisioner.provision { error("Unexpected second install") })
    }

    @Test fun successAloneDoesNotProveTheInstalledPackageIsTrusted() = runTest {
        makeDeviceOwner()
        val result = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching { provisioner.provision { copyApk(it) } }
        }
        packages.installPackage(companion(signer = "other"))
        sendStatus(PackageInstaller.STATUS_SUCCESS)
        assertTrue(result.await().exceptionOrNull() is SecurityException)
    }

    @Test fun confirmationRequestAbandonsTheSessionWithoutShowingAPrompt() = runTest {
        makeDeviceOwner()
        val result = async(start = CoroutineStart.UNDISPATCHED) { provisioner.provision { copyApk(it) } }
        sendStatus(PackageInstaller.STATUS_PENDING_USER_ACTION)
        assertFalse(result.await())
        assertTrue(installer.allSessions.isEmpty())
    }

    @Test fun missingResultTimesOutAndAbandonsTheSession() = runTest {
        makeDeviceOwner()
        assertFalse(provisioner.provision { copyApk(it) })
        assertTrue(installer.allSessions.isEmpty())
    }

    @Test fun cancellingTheWaitAbandonsTheSessionAndRemovesTheStagedApk() = runTest {
        makeDeviceOwner()
        lateinit var staged: File
        val result = async(start = CoroutineStart.UNDISPATCHED) {
            provisioner.provision { staged = it; copyApk(it) }
        }
        assertTrue(staged.exists())
        result.cancelAndJoin()
        assertTrue(result.isCancelled)
        assertFalse(staged.exists())
        assertTrue(installer.allSessions.isEmpty())
    }

    private fun makeDeviceOwner() {
        val policy = requireNotNull(app.getSystemService(DevicePolicyManager::class.java))
        shadowOf(policy).setDeviceOwner(ComponentName(app, ProfileAdmin::class.java))
    }

    private fun signingInfo(signer: String): SigningInfo = Shadow.newInstanceOf(SigningInfo::class.java).also {
        shadowOf(it).setSignatures(arrayOf(Signature(signer.toByteArray())))
    }

    private fun companion(name: String = RESTART_PACKAGE, signer: String = "launcher") = PackageInfo().apply {
        packageName = name
        applicationInfo = ApplicationInfo().apply { packageName = name }
        signingInfo = signingInfo(signer)
    }

    private fun copyApk(apk: File, info: PackageInfo = companion()) {
        apk.writeText("apk")
        packages.setPackageArchiveInfo(apk.path, info)
    }

    private fun sendStatus(status: Int) {
        val id = installer.allSessions.single().sessionId
        app.sendBroadcast(
            Intent("${app.packageName}.RESTART_INSTALL.$id").setPackage(app.packageName)
                .putExtra(PackageInstaller.EXTRA_STATUS, status),
        )
        shadowOf(Looper.getMainLooper()).idle()
    }
}
