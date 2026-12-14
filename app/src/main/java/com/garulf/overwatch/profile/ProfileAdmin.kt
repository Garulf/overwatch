package com.garulf.overwatch.profile

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Process
import android.os.UserHandle
import android.util.Log
import com.garulf.overwatch.MainActivity
import com.garulf.overwatch.OverwatchApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ProfileAdmin : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        val name = intent.getStringExtra(MANAGED_NAME) ?: return
        val app = context.applicationContext as OverwatchApp
        if (!app.container.managedUsers.secondary) return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val policy = requireNotNull(app.getSystemService(DevicePolicyManager::class.java))
                val admin = ComponentName(app, ProfileAdmin::class.java)
                val home = ComponentName(app, MainActivity::class.java)
                val filter = IntentFilter(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addCategory(Intent.CATEGORY_DEFAULT)
                }
                app.container.settingsStore.updateProfiles { existing ->
                    existing.map { person ->
                        if (person.id.isOwner) person.copy(
                            name = name,
                            avatar = AvatarArt.entries.firstOrNull { it.name == intent.getStringExtra(MANAGED_AVATAR) } ?: person.avatar,
                            accent = AccentColor.entries.firstOrNull { it.name == intent.getStringExtra(MANAGED_ACCENT) } ?: person.accent,
                        ) else person
                    }
                }
                policy.addPersistentPreferredActivity(admin, filter, home)
                // Google TV still gives its setup wizard and launcher higher HOME priority after SKIP_SETUP_WIZARD.
                for (pkg in listOf("com.google.android.tungsten.setupwraith", "com.google.android.apps.tv.launcherx")) {
                    policy.setApplicationHidden(admin, pkg, true)
                }
                val resolved = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).resolveActivity(app.packageManager)
                check(resolved == home) { "Managed Home is unavailable" }
                policy.setAffiliationIds(admin, setOf(app.packageName))
                app.container.managedUsers.installSharedApps()
            } catch (failure: Exception) {
                Log.e("ProfileAdmin", "Could not prepare the managed user", failure)
            } finally {
                result.finish()
            }
        }
    }

    override fun onUserSwitched(context: Context, intent: Intent, switchedUser: UserHandle) {
        if (switchedUser != Process.myUserHandle()) return
        val app = context.applicationContext as OverwatchApp
        if (!app.container.managedUsers.primary || app.container.managedUsers.linked.value.isEmpty()) return
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
