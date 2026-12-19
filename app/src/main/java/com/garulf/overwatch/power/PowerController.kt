package com.garulf.overwatch.power

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context

internal fun Context.powerController(): PowerController {
    val policy = getSystemService(DevicePolicyManager::class.java)
    val admin = ComponentName(this, OverwatchAdminReceiver::class.java)
    return PowerController(isAdminActive = { policy?.isAdminActive(admin) == true }, lockNow = { policy?.lockNow() })
}

sealed interface SleepResult {
    data object Locked : SleepResult
    data object NeedsSetup : SleepResult
}

class PowerController(
    private val isAdminActive: () -> Boolean,
    private val lockNow: () -> Unit,
) {
    fun canSleep(): Boolean = try {
        isAdminActive()
    } catch (_: SecurityException) {
        false
    }

    fun sleep(): SleepResult {
        if (!canSleep()) return SleepResult.NeedsSetup
        return try {
            lockNow()
            SleepResult.Locked
        } catch (_: SecurityException) {
            SleepResult.NeedsSetup
        }
    }
}
