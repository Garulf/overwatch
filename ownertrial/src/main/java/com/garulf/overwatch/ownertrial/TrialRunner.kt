package com.garulf.overwatch.ownertrial

import android.app.Activity
import android.app.Instrumentation
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.UserManager

class TrialAdmin : DeviceAdminReceiver()

class TrialRunner : Instrumentation() {
    private var action = "status"

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        action = arguments?.getString("action") ?: "status"
        start()
    }

    override fun onStart() {
        try {
            val result = runTrial(targetContext, action)
            finish(Activity.RESULT_OK, Bundle().apply { putString("result", result) })
        } catch (failure: RuntimeException) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("error", failure.toString()) })
        }
    }
}

internal fun runTrial(context: Context, action: String): String {
    val users = requireNotNull(context.getSystemService(UserManager::class.java))
    val policy = requireNotNull(context.getSystemService(DevicePolicyManager::class.java))
    val admin = ComponentName(context, TrialAdmin::class.java)
    val owner = policy.isDeviceOwnerApp(context.packageName)
    val managed = policy.isProfileOwnerApp(context.packageName)
    if (action == "status") return "deviceOwner=$owner profileOwner=$managed"
    check(users.isUserForeground && users.isUserUnlocked) { "User must be active and unlocked" }

    val affiliation = setOf(context.packageName)
    return when (action) {
        "start" -> {
            check(users.isSystemUser && owner) { "Trial must own the primary device" }
            check(policy.getSecondaryUsers(admin).isEmpty()) { "Another user already exists" }
            policy.setAffiliationIds(admin, affiliation)
            val flags = DevicePolicyManager.MAKE_USER_EPHEMERAL or
                DevicePolicyManager.SKIP_SETUP_WIZARD or DevicePolicyManager.LEAVE_ALL_SYSTEM_APPS_ENABLED
            val guest = checkNotNull(policy.createAndManageUser(admin, "Overwatch trial", admin, null, flags))
            if (!policy.switchUser(admin, guest)) {
                check(policy.removeUser(admin, guest)) { "Switch and trial user cleanup failed" }
                error("Switch failed, trial user removed")
            }
            "Switch requested"
        }
        "logout" -> {
            check(!users.isSystemUser && managed) { "Use logout only in the managed trial user" }
            policy.setAffiliationIds(admin, affiliation)
            check(policy.isAffiliatedUser) { "Unrelated device owner" }
            val result = policy.logoutUser(admin)
            check(result == UserManager.USER_OPERATION_SUCCESS) { "Logout failed ($result)" }
            "Logout requested"
        }
        else -> error("Unknown trial action")
    }
}
