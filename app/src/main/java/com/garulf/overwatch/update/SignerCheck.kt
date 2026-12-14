package com.garulf.overwatch.update

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.Signature
import java.io.File
import java.security.MessageDigest

fun interface SignerCheck {
    fun matchesInstalled(apk: File): Boolean
}

class PackageSignerCheck(private val context: Context) : SignerCheck {
    override fun matchesInstalled(apk: File): Boolean {
        val packages = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val candidate = packages.getPackageArchiveInfo(apk.path, flags)?.signers() ?: return false
        val installed = packages.getPackageInfo(context.packageName, flags).signers() ?: return false
        return sameSigners(candidate, installed)
    }

    private fun android.content.pm.PackageInfo.signers(): List<ByteArray>? =
        signingInfo?.apkContentsSigners?.map(Signature::toByteArray)
}

fun sameSigners(candidate: Collection<ByteArray>, installed: Collection<ByteArray>): Boolean {
    if (candidate.isEmpty()) return false
    return candidate.sha256Set() == installed.sha256Set()
}

private fun Collection<ByteArray>.sha256Set(): Set<String> =
    mapTo(mutableSetOf()) { MessageDigest.getInstance("SHA-256").digest(it).joinToString("") { b -> "%02x".format(b) } }
