package com.garulf.overwatch.update

import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import androidx.core.content.ContextCompat
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val RESTART_PACKAGE = "com.garulf.overwatch.restart"
private const val INSTALL_TIMEOUT_MS = 15_000L
private val installLock = Mutex()

internal class UntrustedRestartApk : SecurityException("Restart APK package or signer mismatch")

internal class RestartProvisioner(private val context: Context) {
    private val packages get() = context.packageManager

    suspend fun ensureInstalled(): Boolean = withContext(Dispatchers.IO) {
        provision { apk ->
            context.assets.open("restart.apk").use { input -> apk.outputStream().use { input.copyTo(it) } }
        }
    }

    internal suspend fun provision(copyAsset: (File) -> Unit): Boolean = installLock.withLock {
        try {
            if (alreadyInstalled()) return@withLock true
            val policy = context.getSystemService(DevicePolicyManager::class.java)
            if (policy?.isDeviceOwnerApp(context.packageName) != true) return@withLock false
            val apk = File.createTempFile("restart-", ".apk", context.cacheDir)
            try {
                copyAsset(apk)
                verify(packages.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES))
                alreadyInstalled() || install(apk)
            } finally {
                apk.delete()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UntrustedRestartApk) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private fun alreadyInstalled(): Boolean {
        val info = try {
            packages.getPackageInfo(RESTART_PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES)
        } catch (_: PackageManager.NameNotFoundException) {
            return false
        }
        verify(info)
        return true
    }

    private fun verify(info: PackageInfo?) {
        val launcher = packages.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        if (info?.packageName != RESTART_PACKAGE || !sameSigners(info.signers(), launcher.signers())) {
            throw UntrustedRestartApk()
        }
    }

    private fun PackageInfo.signers() = signingInfo?.apkContentsSigners?.map(Signature::toByteArray).orEmpty()

    private suspend fun install(apk: File): Boolean {
        val installer = packages.packageInstaller
        val params = updateSessionParams().apply { setAppPackageName(RESTART_PACKAGE) }
        val id = installer.createSession(params)
        var installed = false
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                currentCoroutineContext().ensureActive()
                installed = commit(session, id)
            }
            return installed && alreadyInstalled()
        } finally {
            if (!installed) runCatching { installer.abandonSession(id) }
        }
    }

    private suspend fun commit(session: PackageInstaller.Session, id: Int): Boolean {
        val action = "${context.packageName}.RESTART_INSTALL.$id"
        val done = CompletableDeferred<Boolean>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!intent.hasExtra(PackageInstaller.EXTRA_STATUS)) return
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                done.complete(status == PackageInstaller.STATUS_SUCCESS)
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            val result = PendingIntent.getBroadcast(
                context, id, Intent(action).setPackage(context.packageName),
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_MUTABLE,
            )
            try {
                session.commit(result.intentSender)
                return withTimeoutOrNull(INSTALL_TIMEOUT_MS) { done.await() } == true
            } finally {
                result.cancel()
            }
        } finally {
            context.unregisterReceiver(receiver)
        }
    }
}
