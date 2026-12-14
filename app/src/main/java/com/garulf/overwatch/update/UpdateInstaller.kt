package com.garulf.overwatch.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import java.io.File

const val EXTRA_PERSON = "com.garulf.overwatch.update.PERSON"

private const val APK_NAME = "base.apk"
private const val DM_NAME = "base.dm"
private const val NO_SESSION = -1

interface InstallSessions {
    fun commit(apk: File, dm: File, personInitiated: Boolean)
    fun abandon(sessionId: Int)
}

class PackageInstallerSessions(private val context: Context) : InstallSessions {
    override fun commit(apk: File, dm: File, personInitiated: Boolean) {
        val installer = context.packageManager.packageInstaller
        val sessionId = installer.createSession(updateSessionParams())
        try {
            installer.openSession(sessionId).use { session ->
                sessionEntries(apk, dm).forEach { (name, file) -> session.write(file, name) }
                session.commit(resultSender(context, personInitiated))
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            throw e
        }
    }

    override fun abandon(sessionId: Int) {
        runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
    }

    private fun PackageInstaller.Session.write(file: File, name: String) {
        file.inputStream().use { input ->
            openWrite(name, 0, file.length()).use { output ->
                input.copyTo(output)
                fsync(output)
            }
        }
    }
}

internal fun sessionEntries(apk: File, dm: File): List<Pair<String, File>> = listOf(APK_NAME to apk, DM_NAME to dm)

internal fun updateSessionParams(): PackageInstaller.SessionParams =
    PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    }

internal fun resultIntent(context: Context, personInitiated: Boolean): Intent =
    Intent(context, UpdateResultReceiver::class.java).putExtra(EXTRA_PERSON, personInitiated)

private fun resultSender(context: Context, personInitiated: Boolean) =
    PendingIntent.getBroadcast(
        context,
        if (personInitiated) 1 else 0,
        resultIntent(context, personInitiated),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    ).intentSender

sealed interface InstallOutcome {
    data object Success : InstallOutcome
    data object Aborted : InstallOutcome
    data class NeedsUser(val confirm: Intent, val sessionId: Int) : InstallOutcome
    data class Failed(val message: String?) : InstallOutcome
}

fun outcomeOf(intent: Intent): InstallOutcome =
    when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
        PackageInstaller.STATUS_SUCCESS -> InstallOutcome.Success
        PackageInstaller.STATUS_PENDING_USER_ACTION -> intent.confirmRequest()
        PackageInstaller.STATUS_FAILURE_ABORTED -> InstallOutcome.Aborted
        else -> InstallOutcome.Failed(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }

@Suppress("DEPRECATION")
private fun Intent.confirmRequest(): InstallOutcome {
    val confirm = getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
    val sessionId = getIntExtra(PackageInstaller.EXTRA_SESSION_ID, NO_SESSION)
    return if (confirm != null) InstallOutcome.NeedsUser(confirm, sessionId) else InstallOutcome.Failed("No confirmation intent")
}
