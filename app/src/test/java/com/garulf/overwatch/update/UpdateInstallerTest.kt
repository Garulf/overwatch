package com.garulf.overwatch.update

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateInstallerTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Application = ApplicationProvider.getApplicationContext()

    private fun fileWith(name: String, text: String): File =
        folder.newFile(name).apply { writeText(text) }

    @Test
    fun sessionHasApkAndDm() {
        val apk = fileWith("update.apk", "apk-bytes")
        val dm = fileWith("update.dm", "dm-bytes")
        assertEquals(listOf("base.apk" to apk, "base.dm" to dm), sessionEntries(apk, dm))

        PackageInstallerSessions(context).commit(apk, dm, personInitiated = false)

        assertEquals(1, context.packageManager.packageInstaller.allSessions.size)
    }

    @Test
    fun abandonDropsACommittedSession() {
        val sessions = PackageInstallerSessions(context)
        sessions.commit(fileWith("update.apk", "apk-bytes"), fileWith("update.dm", "dm-bytes"), personInitiated = false)
        val installer = context.packageManager.packageInstaller

        sessions.abandon(installer.allSessions.single().sessionId)

        assertTrue(installer.allSessions.isEmpty())
    }

    @Test
    fun failedWriteAbandonsTheSession() {
        val missing = File(folder.root, "missing.apk")
        val dm = fileWith("update.dm", "dm-bytes")

        val thrown = runCatching { PackageInstallerSessions(context).commit(missing, dm, personInitiated = false) }

        assertTrue(thrown.exceptionOrNull() is java.io.IOException)
        assertTrue(context.packageManager.packageInstaller.allSessions.isEmpty())
    }

    @Test
    fun sessionParamsRequireNoUserAction() {
        val params = updateSessionParams()
        assertEquals(PackageInstaller.SessionParams.MODE_FULL_INSTALL, readField(params, "mode"))
        assertEquals(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED, readField(params, "requireUserAction"))
    }

    @Test
    fun commitStatusIntentTargetsTheReceiverAndCarriesWhoAsked() {
        val intent = resultIntent(context, personInitiated = true)
        assertEquals(UpdateResultReceiver::class.java.name, intent.component?.className)
        assertTrue(intent.getBooleanExtra(EXTRA_PERSON, false))
        assertFalse(resultIntent(context, personInitiated = false).getBooleanExtra(EXTRA_PERSON, true))
    }

    @Test
    fun outcomeMapsStatuses() {
        assertEquals(InstallOutcome.Success, outcomeOf(statusIntent(PackageInstaller.STATUS_SUCCESS)))

        val confirm = Intent("confirm")
        val pending = outcomeOf(
            statusIntent(PackageInstaller.STATUS_PENDING_USER_ACTION)
                .putExtra(Intent.EXTRA_INTENT, confirm)
                .putExtra(PackageInstaller.EXTRA_SESSION_ID, 42),
        )
        assertSame(confirm, (pending as InstallOutcome.NeedsUser).confirm)
        assertEquals(42, pending.sessionId)

        val failed = outcomeOf(
            statusIntent(PackageInstaller.STATUS_FAILURE).putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, "nope"),
        )
        assertEquals(InstallOutcome.Failed("nope"), failed)
        assertEquals(InstallOutcome.Aborted, outcomeOf(statusIntent(PackageInstaller.STATUS_FAILURE_ABORTED)))
    }

    private fun statusIntent(status: Int) = Intent().putExtra(PackageInstaller.EXTRA_STATUS, status)

    private fun readField(params: PackageInstaller.SessionParams, name: String): Any? =
        PackageInstaller.SessionParams::class.java.getDeclaredField(name).apply { isAccessible = true }.get(params)
}
