package com.garulf.overwatch.quick

import android.app.Application
import android.provider.Settings
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.SettingsLocks
import com.garulf.overwatch.settings.settingsAccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class QuickSettingsModelTest {
    private fun items(state: QuickSystemState = QuickSystemState(), lowEffects: Boolean = false) =
        quickGroups(state, lowEffects).flatMap { it.items }

    @Test
    fun groupsFollowTheSteamOrderAdaptedForTv() {
        assertEquals(listOf("Audio", "Display", "Connections", "System"), quickGroups(QuickSystemState(), false).map { it.header })
    }

    @Test
    fun volumeLeadsAudioOnlyWhenTheDeviceAllowsIt() {
        assertTrue(items().none { it is QuickItem.Volume })
        val level = VolumeLevel(5, 15)
        val audio = quickGroups(QuickSystemState(volume = level), false).first()
        assertEquals(QuickItem.Volume(level), audio.items.first())
    }

    @Test
    fun everyAndroidSettingsRowIsLockedForAGuestWhileLauncherRowsStayOpen() {
        val locked = items(QuickSystemState(ownerLocked = true))
        val system = locked.filterIsInstance<QuickItem.System>()
        assertEquals(SystemLink.entries.toSet(), system.map { it.link }.toSet())
        assertTrue(system.all { it.locked })
        assertTrue(QuickItem.LauncherSettings in locked)
        assertEquals(setOf(QuickToggle.LAUNCHER_SOUNDS, QuickToggle.LOW_EFFECTS), locked.filterIsInstance<QuickItem.Toggle>().map { it.toggle }.toSet())
        assertTrue(items().filterIsInstance<QuickItem.System>().none { it.locked })
    }

    @Test
    fun togglesReflectCurrentValues() {
        val toggles = items(QuickSystemState(uiSounds = false), lowEffects = true).filterIsInstance<QuickItem.Toggle>().associate { it.toggle to it.on }
        assertEquals(mapOf(QuickToggle.LAUNCHER_SOUNDS to false, QuickToggle.LOW_EFFECTS to true), toggles)
    }

    @Test
    fun connectionRowsCarryNetworkAndRemoteStatus() {
        val state = QuickSystemState(network = NetworkKind.ETHERNET, remote = RemoteStatus(connected = true, batteryPercent = 42))
        val status = items(state).filterIsInstance<QuickItem.System>().associate { it.link to it.status }
        assertEquals("Ethernet", status[SystemLink.NETWORK])
        assertEquals("Remote 42%", status[SystemLink.ACCESSORIES])
        assertEquals(null, status[SystemLink.DISPLAY])
    }

    @Test
    fun labelsStatusText() {
        assertEquals("Wi-Fi", networkLabel(NetworkKind.WIFI))
        assertEquals("Offline", networkLabel(NetworkKind.NONE))
        assertEquals("Remote off", remoteLabel(RemoteStatus(connected = false)))
        assertEquals("Remote on", remoteLabel(RemoteStatus(connected = true)))
    }

    @Test
    fun onlyGuestsOfAPinProtectedOwnerAreLocked() {
        val guest = OWNER_SEED.copy(id = ProfileId("guest"), name = "Guest")
        val protectedOwner = OWNER_SEED.copy(pinHash = "hash")
        fun deviceLocked(active: ProfileId, profiles: List<Profile>) =
            settingsAccess(active, profiles, SettingsLocks()).isLocked(SettingsArea.DEVICE)
        assertTrue(deviceLocked(guest.id, emptyList()))
        assertTrue(deviceLocked(guest.id, listOf(protectedOwner, guest)))
        assertFalse(deviceLocked(OWNER_PROFILE, listOf(protectedOwner, guest)))
        assertFalse(deviceLocked(guest.id, listOf(OWNER_SEED, guest)))
    }

    @Test
    fun volumePercentRoundsAndHandlesAnEmptyRange() {
        assertEquals(33, VolumeLevel(5, 15).percent)
        assertEquals(0, VolumeLevel(0, 0).percent)
    }

    @Test
    fun systemLinksOpenTheMatchingAndroidScreens() {
        assertEquals(Settings.ACTION_DREAM_SETTINGS, SystemLink.SCREENSAVER.intent().action)
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, SystemLink.ACCESSORIES.intent().action)
        assertEquals(Settings.ACTION_WIFI_SETTINGS, SystemLink.NETWORK.intent().action)
    }
}
