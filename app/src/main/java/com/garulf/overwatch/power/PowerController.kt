package com.garulf.overwatch.power

sealed interface SleepResult {
    data object Locked : SleepResult
    data object NeedsSetup : SleepResult
}

class PowerController(
    private val isAdminActive: () -> Boolean,
    private val lockNow: () -> Unit,
) {
    fun sleep(): SleepResult {
        if (!isAdminActive()) return SleepResult.NeedsSetup
        return try {
            lockNow()
            SleepResult.Locked
        } catch (_: SecurityException) {
            SleepResult.NeedsSetup
        }
    }
}
