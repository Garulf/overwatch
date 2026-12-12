package com.garulf.overwatch.ownertrial

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.UserManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrialTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val admin get() = ComponentName(context, TrialAdmin::class.java)
    private val policy get() = requireNotNull(context.getSystemService(DevicePolicyManager::class.java))
    private val users get() = requireNotNull(context.getSystemService(UserManager::class.java))

    @Before
    fun foregroundPrimary() {
        shadowOf(users).setIsSystemUser(true)
        shadowOf(users).setUserForeground(true)
        shadowOf(users).setUserUnlocked(true)
    }

    @Test
    fun unenrolledTrialCannotCreateUsers() {
        assertEquals("deviceOwner=false profileOwner=false", runTrial(context, "status"))
        rejected("start", "Trial must own the primary device")
    }

    @Test
    fun primaryOwnerCannotLogOutOrRunUnknownCommands() {
        shadowOf(policy).setDeviceOwner(admin)
        assertEquals("deviceOwner=true profileOwner=false", runTrial(context, "status"))
        rejected("logout", "Use logout only in the managed trial user")
        rejected("remove", "Unknown trial action")
    }

    @Test
    fun inactiveOwnerCannotBeginATrial() {
        shadowOf(policy).setDeviceOwner(admin)
        shadowOf(users).setUserForeground(false)
        rejected("start", "User must be active and unlocked")
        shadowOf(users).setUserForeground(true)
        shadowOf(users).setUserUnlocked(false)
        rejected("start", "User must be active and unlocked")
    }

    @Test
    fun unmanagedSecondaryCannotLogOutOrCreateUsers() {
        shadowOf(users).setIsSystemUser(false)
        rejected("logout", "Use logout only in the managed trial user")
        rejected("start", "Trial must own the primary device")
    }

    private fun rejected(action: String, message: String) {
        val error = assertThrows(IllegalStateException::class.java) { runTrial(context, action) }
        assertEquals(message, error.message)
    }
}
