package com.garulf.overwatch.profile

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.UserManager
import android.provider.Settings
import com.garulf.overwatch.MainActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

private const val TV_SETUP = "com.google.android.tungsten.setupwraith"
private const val TV_SETUP_COMPLETE = "tv_user_setup_complete"

internal interface ManagedHome {
    val hasTvSetup: Boolean
    val inBackground: Boolean
    val userSetupComplete: Boolean
    val setupComplete: Boolean
    val setupHidden: Boolean
    fun showSetup()
    fun hideSetup()
    fun resolvesToOverwatch(): Boolean
}

internal class AndroidManagedHome(private val context: Context) : ManagedHome {
    private val policy = requireNotNull(context.getSystemService(DevicePolicyManager::class.java))
    private val users = requireNotNull(context.getSystemService(UserManager::class.java))
    private val admin = ComponentName(context, ProfileAdmin::class.java)

    override val hasTvSetup: Boolean
        get() = try {
            val info = context.packageManager.getApplicationInfo(TV_SETUP, PackageManager.MATCH_UNINSTALLED_PACKAGES)
            val required = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_INSTALLED
            info.flags and required == required
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    override val inBackground get() = !users.isUserForeground && users.isUserUnlocked
    override val userSetupComplete get() = Settings.Secure.getInt(context.contentResolver, "user_setup_complete", 0) == 1
    override val setupComplete get() = Settings.Secure.getInt(context.contentResolver, TV_SETUP_COMPLETE, 0) != 0
    override val setupHidden get() = policy.isApplicationHidden(admin, TV_SETUP)

    override fun showSetup() {
        check(policy.setApplicationHidden(admin, TV_SETUP, false)) { "Could not make Google TV Setup available" }
    }

    override fun hideSetup() {
        policy.setApplicationHidden(admin, TV_SETUP, true)
        check(setupHidden) { "Google TV Setup is still visible" }
    }

    override fun resolvesToOverwatch(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return intent.resolveActivity(context.packageManager) == ComponentName(context, MainActivity::class.java)
    }
}

internal suspend fun ManagedHome.prepareHome(): Boolean {
    val ready = !hasTvSetup || finishTvSetup()
    check(resolvesToOverwatch()) { "Managed Home is unavailable" }
    return ready
}

private suspend fun ManagedHome.finishTvSetup(): Boolean {
    val hidden = setupHidden
    if (hidden && setupComplete) return true
    if (hidden && (!userSetupComplete || !inBackground)) return false
    try {
        // Android redelivers BOOT_COMPLETED to a restored system app in an unlocked user.
        // Google TV Setup copies user_setup_complete to the TV-specific flag there.
        if (hidden) showSetup()
        withTimeoutOrNull(3_000) {
            while (!setupComplete && inBackground) delay(100)
        }
        return setupComplete
    } finally {
        hideSetup()
    }
}
