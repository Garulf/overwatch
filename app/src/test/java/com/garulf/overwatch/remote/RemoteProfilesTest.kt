package com.garulf.overwatch.remote

import android.app.Application
import android.content.Context
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RemoteProfilesTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val active = MutableStateFlow<ProfileId?>(OWNER_PROFILE)
    private val first = ProfileId("p00000001")
    private val second = ProfileId("p00000002")
    private val guide = Binding(
        RemoteModel.ONN, RemoteButton.GUIDE, RemoteKey("living", KeyEvent.KEYCODE_GUIDE, 358), RemoteAction.QUICK,
    )
    private val home = guide.copy(button = RemoteButton.HOME, key = RemoteKey("living", KeyEvent.KEYCODE_HOME, 102))
    private val custom = guide.copy(action = RemoteAction.GAMES)
    private val prefs = app.getSharedPreferences("living", Context.MODE_PRIVATE)
    private fun load(tv: String = "living", secondary: Boolean = false) = RemoteControls(
        app.getSharedPreferences(tv, Context.MODE_PRIVATE), MutableStateFlow(null), active, secondary,
    )

    private val RemoteControls.state get() = editor.value
    private fun RemoteControls.bind(binding: Binding) = assign(state, null, binding)
    private fun RemoteControls.switch(profile: ProfileId) {
        this@RemoteProfilesTest.active.value = profile
        refresh()
    }

    @Test fun permissionControlsOnlyThePersonalLayerAndStaleEditorsCannotChangeIt() {
        val tv = load()
        tv.bind(guide)
        tv.bind(home)
        val owner = tv.state
        tv.switch(first)
        tv.setAllowOverrides(owner, true)
        tv.setAllowOverrides(tv.state, true)
        tv.bind(custom)
        tv.clear(tv.state, home)
        assertFalse(tv.state.canEdit)
        assertEquals(owner.layout, tv.state.layout)

        tv.switch(OWNER_PROFILE)
        tv.setAllowOverrides(tv.state, true)
        tv.switch(first)
        tv.assign(tv.state, guide, custom)
        val stale = tv.state
        assertEquals(listOf(custom), stale.editable)
        assertEquals(custom, stale.layout.resolve(guide.key))
        assertEquals(home, stale.layout.resolve(home.key))
        tv.switch(second)
        tv.reset(stale)
        assertEquals(owner.layout, tv.state.layout)
        tv.switch(OWNER_PROFILE)
        val replacement = home.copy(action = RemoteAction.SEARCH)
        tv.bind(replacement)
        tv.setAllowOverrides(tv.state, false)
        tv.switch(first)
        tv.reset(stale)
        assertEquals(guide, tv.state.layout.resolve(guide.key))
        assertTrue(tv.state.editable.isEmpty())
        tv.switch(OWNER_PROFILE)
        tv.setAllowOverrides(tv.state, true)
        tv.switch(first)
        assertEquals(custom, tv.state.layout.resolve(guide.key))
        assertEquals(replacement, tv.state.layout.resolve(home.key))
        tv.clear(tv.state, custom)
        assertEquals(guide, tv.state.layout.resolve(guide.key))
        assertTrue(tv.snapshot().overrides.isEmpty())
    }

    @Test fun legacyOwnerLayoutTravelsWithoutDeviceIdOrLocalPauseAndPeersKeepTheirOwnLearnedKeys() {
        val previous = RemoteLayout(enabled = false).assign(guide)
        prefs.edit().putString("layout", Json.encodeToString(previous)).apply()
        val living = load()
        assertEquals(previous, living.state.layout)
        val other = load("bedroom")
        val bedroom = guide.key.copy(descriptor = "bedroom")
        val snapshot = living.snapshot()
        assertEquals("", snapshot.owner.single().key.descriptor)
        other.applySync(other.snapshot(), snapshot)
        assertEquals(guide.action, other.state.layout.resolve(bedroom)?.action)
        assertNull(other.state.layout.resolve(bedroom.copy(scan = 0)))
        val local = guide.copy(key = bedroom.copy(scan = 359))
        other.assign(other.state, other.state.layout.bindings.single(), local)
        living.applySync(snapshot, other.snapshot())
        living.setEnabled(living.state, true)
        assertEquals(guide, living.state.layout.resolve(guide.key))
        living.bind(custom)
        other.applySync(other.snapshot(), living.snapshot())
        assertEquals(local.copy(action = custom.action), load("bedroom").state.layout.resolve(local.key))
        assertNull(other.state.layout.resolve(guide.key))
        living.reset(living.state)
        other.applySync(other.snapshot(), living.snapshot())
        assertTrue(load("bedroom").state.layout.bindings.isEmpty())
    }

    @Test fun resetAndEmergencyPauseStayWithTheCurrentProfileAndDeletionForgetsBoth() {
        val tv = load()
        tv.bind(guide)
        tv.setAllowOverrides(tv.state, true)
        tv.switch(first)
        tv.bind(custom)
        tv.reset(tv.state)
        assertEquals(listOf(guide), tv.state.layout.bindings)
        tv.bind(custom)
        val before = tv.snapshot()
        assertTrue(tv.pauseOnBack(KeyEvent(0, 3000, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0)) {})
        assertEquals(before, tv.snapshot())
        assertFalse(load().state.layout.enabled)
        tv.switch(OWNER_PROFILE)
        assertTrue(tv.state.layout.enabled)
        tv.forget(first)
        tv.switch(first)
        assertEquals(RemoteLayout().assign(guide), load().state.layout)
    }

    @Test fun separateAndroidUserCanOnlySubmitItsOwnOverridesWithCurrentPermission() {
        val owner = load()
        owner.bind(guide)
        val user = load("secondary", secondary = true)
        fun poll() {
            val edit = user.pendingEdit()
            user.receiveManaged(owner.forManaged(first, edit), edit)
        }
        poll()
        assertFalse(user.state.owner)
        assertFalse(user.state.canEdit)
        user.setAllowOverrides(user.state, true)
        user.bind(custom)
        assertEquals(listOf(guide), user.state.layout.bindings)
        assertNull(user.pendingEdit())
        owner.setAllowOverrides(owner.state, true)
        poll()
        user.bind(custom)
        val edit = requireNotNull(user.pendingEdit())
        poll()
        assertNull(user.pendingEdit())
        assertEquals(listOf(custom), user.state.layout.bindings)
        assertFalse(load("secondary", secondary = true).state.canEdit)
        user.disconnectManaged()
        assertFalse(user.state.canEdit)
        assertEquals(listOf(guide), user.state.layout.bindings)
        poll()
        assertEquals(listOf(custom), user.state.layout.bindings)
        assertEquals(edit.after, owner.snapshot().overrides.getValue(first.value))
        assertTrue(owner.forManaged(second, null).personal.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { owner.forManaged(OWNER_PROFILE, edit) }

        user.reset(user.state)
        owner.setAllowOverrides(owner.state, false)
        poll()
        assertFalse(user.state.canEdit)
        assertEquals(listOf(guide), user.state.layout.bindings)
        assertEquals(edit.after, owner.snapshot().overrides.getValue(first.value))
        assertEquals(listOf(guide), owner.state.layout.bindings)
    }

    @Test fun personalActionFollowsTheButtonWhenTheOwnerLearnsItAgain() {
        val tv = load()
        tv.bind(guide)
        tv.setAllowOverrides(tv.state, true)
        tv.switch(first)
        tv.assign(tv.state, guide, custom)
        tv.switch(OWNER_PROFILE)
        val newKey = guide.key.copy(scan = 359)
        tv.bind(guide.copy(key = newKey))
        tv.switch(first)
        assertNull(tv.layout.resolve(guide.key))
        assertEquals(custom.copy(key = newKey), tv.layout.resolve(newKey))
    }

    @Test fun sceneShadowsOnlyThisTvsBindingAndRemovingItRevealsTheLatestSyncedAction() {
        val tv = load()
        tv.bind(guide)
        val portable = tv.snapshot()
        val scene = guide.copy(action = RemoteAction.SCENE, sceneKey = java.util.UUID.randomUUID().toString())
        tv.assign(tv.state, guide, scene)
        assertEquals(scene, load().layout.resolve(guide.key))
        assertEquals(portable, tv.snapshot())
        assertEquals(listOf(guide), tv.forManaged(first, null).owner)
        val peer = load("bedroom")
        peer.applySync(peer.snapshot(), tv.snapshot())
        assertEquals(RemoteAction.QUICK, peer.layout.resolve(guide.key)?.action)
        peer.bind(custom.copy(key = guide.key.copy(descriptor = "bedroom")))
        tv.applySync(portable, peer.snapshot())
        assertEquals(scene, tv.layout.resolve(guide.key))
        tv.clear(tv.state, scene)
        assertEquals(custom, tv.layout.resolve(guide.key))
        tv.bind(scene)
        tv.reset(tv.state)
        assertTrue(load().layout.bindings.isEmpty())
    }

    @Test fun personalSceneStaysLocalObeysPermissionAndIsForgottenWithItsProfile() {
        val tv = load()
        tv.bind(guide)
        tv.setAllowOverrides(tv.state, true)
        tv.switch(first)
        val scene = custom.copy(action = RemoteAction.SCENE, sceneKey = java.util.UUID.randomUUID().toString())
        tv.bind(scene)
        assertEquals(scene, tv.layout.resolve(guide.key))
        assertTrue(tv.snapshot().overrides.isEmpty())
        tv.switch(OWNER_PROFILE)
        tv.setAllowOverrides(tv.state, false)
        tv.switch(first)
        assertEquals(guide, tv.layout.resolve(guide.key))
        tv.forget(first)
        tv.switch(OWNER_PROFILE)
        tv.setAllowOverrides(tv.state, true)
        tv.switch(first)
        assertEquals(guide, tv.layout.resolve(guide.key))
        val user = load("separate", secondary = true)
        user.receiveManaged(tv.forManaged(first, null), null)
        user.bind(scene)
        assertNull(user.pendingEdit())
        assertEquals(scene, user.layout.resolve(guide.key))
        user.disconnectManaged()
        assertEquals(guide, user.layout.resolve(guide.key))
    }

    @Test fun concurrentSyncCannotOverwriteANewerLocalAction() {
        val tv = load()
        tv.bind(guide)
        val before = tv.snapshot()
        tv.bind(custom)
        tv.applySync(before, RemoteBindings(allowOverrides = true))
        assertEquals(listOf(custom), tv.state.layout.bindings)
        assertTrue(tv.state.allowOverrides)
    }
}
