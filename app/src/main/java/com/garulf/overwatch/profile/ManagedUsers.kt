package com.garulf.overwatch.profile

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.PersistableBundle
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import android.view.inputmethod.InputMethodManager
import com.garulf.overwatch.games.play.MOONLIGHT_PACKAGE
import com.garulf.overwatch.plex.play.PLEX_PACKAGE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val MANAGED_NAME = "profileName"
internal const val MANAGED_AVATAR = "profileAvatar"
internal const val MANAGED_ACCENT = "profileAccent"

private const val REMOTE_BRIDGE = "com.google.android.tv.remote.service/.ImeBridgeService"
private const val GBOARD = "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"

private const val JELLYFIN_PACKAGE = "org.jellyfin.androidtv"
private val SHARED_APPS = listOf(PLEX_PACKAGE, JELLYFIN_PACKAGE, MOONLIGHT_PACKAGE)

internal fun sharedAppsMissing(installed: (String) -> Boolean) = SHARED_APPS.filterNot(installed)

internal fun tvKeyboardFor(selected: String?, enabled: () -> List<String>): String? {
    if (selected != REMOTE_BRIDGE) return null
    return enabled().firstOrNull { it == GBOARD }
}

class ManagedUsers(private val context: Context) {
    private val policy = requireNotNull(context.getSystemService(DevicePolicyManager::class.java))
    private val users = requireNotNull(context.getSystemService(UserManager::class.java))
    private val admin = ComponentName(context, ProfileAdmin::class.java)
    private val links = context.getSharedPreferences("android_users", Context.MODE_PRIVATE)
    private val mutableLinked = MutableStateFlow(links.all.keys.map(::ProfileId).toSet())
    val linked = mutableLinked.asStateFlow()
    private val lock = Mutex()
    private var verifiedHome = false
    internal val transition = UserSwitchTransition(context)

    val primary get() = users.isSystemUser && policy.isDeviceOwnerApp(context.packageName) && policy.isAdminActive(admin)
    val secondary get() = !users.isSystemUser && policy.isProfileOwnerApp(context.packageName) && policy.isAdminActive(admin)

    // Google TV can leave the phone remote's headless IME selected after a user switch.
    fun restoreTvKeyboard() {
        try {
            val key = Settings.Secure.DEFAULT_INPUT_METHOD
            val selected = Settings.Secure.getString(context.contentResolver, key)
            val keyboard = tvKeyboardFor(selected) {
                val input = context.getSystemService(InputMethodManager::class.java)
                input?.enabledInputMethodList.orEmpty().map { it.id }
            } ?: return
            if (!users.isUserForeground || !users.isUserUnlocked || !(primary || secondary)) return
            if (Settings.Secure.getString(context.contentResolver, key) == selected) {
                policy.setSecureSetting(admin, key, keyboard)
            }
        } catch (e: RuntimeException) {
            Log.w("ManagedUsers", "Could not restore the TV keyboard", e)
        }
    }

    // Apps installed by the user exist only for the user that installed them; affiliated users copy them in.
    fun installSharedApps() {
        if (!(primary || secondary) || !users.isUserUnlocked || !policy.isAffiliatedUser) return
        for (pkg in sharedAppsMissing(::installedHere)) {
            try {
                if (!policy.installExistingPackage(admin, pkg)) Log.i("ManagedUsers", "$pkg is not on this TV")
            } catch (e: RuntimeException) {
                Log.w("ManagedUsers", "Could not install $pkg for this user", e)
            }
        }
    }

    private fun installedHere(pkg: String) = try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun requirePrimary() {
        check(primary && users.isUserForeground && users.isUserUnlocked)
    }

    private fun lookup(serial: Long): UserHandle? {
        check(serial >= 0)
        return policy.getSecondaryUsers(admin).singleOrNull { users.getSerialNumberForUser(it) == serial }
    }

    suspend fun create(profile: Profile) = lock.withLock {
        withContext(Dispatchers.IO + NonCancellable) {
            requirePrimary()
            val id = profile.id
            check(!id.isOwner && !links.contains(id.value))
            policy.setAffiliationIds(admin, setOf(context.packageName))
            val extras = PersistableBundle().apply {
                putString(MANAGED_NAME, profile.name)
                putString(MANAGED_AVATAR, profile.avatar.name)
                putString(MANAGED_ACCENT, profile.accent.name)
            }
            val user = checkNotNull(
                policy.createAndManageUser(
                    admin, profile.name, admin, extras,
                    DevicePolicyManager.SKIP_SETUP_WIZARD or DevicePolicyManager.LEAVE_ALL_SYSTEM_APPS_ENABLED,
                ),
            )
            try {
                val serial = users.getSerialNumberForUser(user)
                check(lookup(serial) == user && serial !in links.all.values)
                prepare(user)
                check(links.edit().putLong(id.value, serial).commit())
                mutableLinked.value += id
            } catch (failure: Exception) {
                policy.removeUser(admin, user)
                throw failure
            }
        }
    }

    private suspend fun prepare(user: UserHandle) {
        check(policy.startUserInBackground(admin, user) == UserManager.USER_OPERATION_SUCCESS)
        // The secondary admin affiliates only after its first boot has configured Home.
        check(withTimeoutOrNull(75_000) {
            while (user !in policy.getBindDeviceAdminTargetUsers(admin)) delay(300)
            true
        } == true)
    }

    internal suspend fun prepareHomeForOwner(caller: UserHandle, previousRemotes: IntArray?): Boolean = lock.withLock {
        check(secondary && policy.isAffiliatedUser && !users.isUserForeground && users.isUserUnlocked)
        check(policy.getBindDeviceAdminTargetUsers(admin).singleOrNull() == caller)
        if (!verifiedHome) verifiedHome = AndroidManagedHome(context).prepareHome()
        transition.expectArrival(previousRemotes)
        verifiedHome
    }

    private suspend fun prepareSwitch(id: ProfileId, previousRemotes: IntArray?): UserHandle {
        val serial = links.getLong(id.value, -1)
        val target = checkNotNull(lookup(serial))
        check(target in policy.getBindDeviceAdminTargetUsers(admin))
        val result = policy.startUserInBackground(admin, target)
        // Android checks the running-user limit even when the target is already running.
        check(result == UserManager.USER_OPERATION_SUCCESS || result == UserManager.USER_OPERATION_ERROR_MAX_RUNNING_USERS)
        if (!ManagedPickerClient(context).prepareHome(target, previousRemotes)) {
            Log.w("ManagedUsers", "TV setup still pending, will retry on the next switch")
        }
        check(lookup(serial) == target && target in policy.getBindDeviceAdminTargetUsers(admin))
        return target
    }

    suspend fun remove(id: ProfileId) = lock.withLock {
        withContext(Dispatchers.IO + NonCancellable) {
            requirePrimary()
            check(!id.isOwner && links.contains(id.value))
            val user = checkNotNull(lookup(links.getLong(id.value, -1)))
            check(policy.removeUser(admin, user))
            check(links.edit().remove(id.value).commit())
            mutableLinked.value -= id
        }
    }

    suspend fun switchIfLinked(id: ProfileId, session: ProfileSession): Boolean = lock.withLock {
        if (id !in linked.value) return false
        try {
            withContext(Dispatchers.IO) {
                requirePrimary()
                val user = prepareSwitch(id, transition.depart())
                requirePrimary()
                session.requirePicker()
                check(policy.switchUser(admin, user))
                check(withTimeoutOrNull(10_000) {
                    while (users.isUserForeground) delay(150)
                    true
                } == true)
                true
            }
        } catch (failure: Exception) {
            transition.cancelDeparture()
            throw failure
        }
    }

    @Suppress("DEPRECATION")
    suspend fun release() = lock.withLock {
        withContext(Dispatchers.IO) {
            requirePrimary()
            check(links.all.isEmpty() && policy.getSecondaryUsers(admin).isEmpty())
            policy.clearDeviceOwnerApp(context.packageName)
            check(!primary)
        }
    }

    internal fun profileFor(caller: UserHandle): ProfileId {
        check(primary && !users.isUserForeground && users.isUserUnlocked)
        check(caller in policy.listForegroundAffiliatedUsers())
        check(caller in policy.getBindDeviceAdminTargetUsers(admin))
        val serial = users.getSerialNumberForUser(caller)
        check(serial >= 0)
        return ProfileId(links.all.entries.single { it.value == serial }.key)
    }

    internal suspend fun switchFrom(
        caller: UserHandle,
        id: ProfileId,
        session: ProfileSession,
        previousRemotes: IntArray?,
    ) = lock.withLock {
        check(profileFor(caller) != id)
        if (id in linked.value) {
            val target = prepareSwitch(id, previousRemotes)
            check(profileFor(caller) != id)
            check(policy.switchUser(admin, target))
        } else {
            // Logout stops the outgoing user's Bluetooth service before Android has switched.
            transition.expectArrival(previousRemotes)
            check(policy.switchUser(admin, null))
            session.acceptSelection(id)
        }
    }
}
