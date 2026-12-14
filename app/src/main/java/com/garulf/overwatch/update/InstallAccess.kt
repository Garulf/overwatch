package com.garulf.overwatch.update

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class InstallAccess(private val context: Context) {
    private val _granted = MutableStateFlow(granted())

    val granted: StateFlow<Boolean> = _granted

    fun refresh() {
        _granted.value = granted()
    }

    fun settingsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun granted(): Boolean {
        val policy = context.getSystemService(DevicePolicyManager::class.java)
        return context.packageManager.canRequestPackageInstalls() || policy?.isDeviceOwnerApp(context.packageName) == true
    }
}
