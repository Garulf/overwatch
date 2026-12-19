package com.garulf.overwatch.remote

import android.app.Application
import android.content.Context
import android.view.InputDevice
import android.view.KeyEvent
import android.view.KeyEvent.ACTION_DOWN
import android.view.KeyEvent.ACTION_UP
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.profile.OWNER_SEED
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RemoteControlsTest {
    private val preferences = ApplicationProvider.getApplicationContext<Application>()
        .getSharedPreferences("remote", Context.MODE_PRIVATE)
    private fun load() = RemoteControls(preferences, MutableStateFlow(null), MutableStateFlow(OWNER_SEED.id))

    private fun RemoteControls.save(layout: RemoteLayout) {
        setModel(editor.value, layout.model)
        setEnabled(editor.value, layout.enabled)
        layout.bindings.forEach { assign(editor.value, null, it) }
    }

    private val controls = load()
    private val guide = RemoteKey("onn", KeyEvent.KEYCODE_GUIDE, 358)
    private val back = RemoteKey("onn", KeyEvent.KEYCODE_BACK, 158)
    private val shortcut = Binding(RemoteModel.ONN, RemoteButton.GUIDE, guide, RemoteAction.SEARCH)
    private val presses = KeyPresses()
    private val sent = mutableListOf<KeyEvent>()
    private val actions = mutableListOf<Binding>()
    private var allowed = true
    private var pauses = 0
    private val launcher = LauncherRemote(
        controls, allowed = { allowed }, sendKey = { sent += it }, runAction = { actions += it },
        onPauseBindings = { pauses++ },
    ).also { controls.launcher = it }

    private fun dispatch(
        key: RemoteKey,
        action: Int,
        elapsed: Long = 0,
        repeat: Int = 0,
        device: Int = 7,
        canceled: Boolean = false,
    ): Boolean {
        val event = KeyEvent(
            100L, 100L + elapsed, action, key.code, repeat, 0, device, key.scan,
            if (canceled) KeyEvent.FLAG_CANCELED else 0, InputDevice.SOURCE_DPAD,
        )
        return presses.dispatch(event) { controls.capture(key) ?: launcher.handler(key) }
    }

    @Test fun corruptLayoutFallsBackToDefaultsAndCanBeReplaced() {
        preferences.edit().putBoolean("layout", true).apply()
        assertEquals(RemoteLayout(), load().layout)
        preferences.edit().putString("layout", "{").apply()
        val restored = load()
        assertEquals(RemoteLayout(), restored.layout)
        val next = RemoteLayout(model = RemoteModel.STREAMER)
            .assign(shortcut.copy(action = RemoteAction.OPEN_APP, packageName = "org.example.player"))
        restored.save(next)
        assertEquals(next, restored.layout)
        assertEquals(next, load().layout)
    }

    @Test fun onlyTheMatchingReleaseRunsTheActionChosenOnFirstDown() {
        controls.save(RemoteLayout().assign(shortcut))
        assertTrue(dispatch(guide, ACTION_DOWN))
        controls.save(RemoteLayout().assign(shortcut.copy(action = RemoteAction.APPS)))
        assertTrue(dispatch(guide, ACTION_DOWN, repeat = 1))
        assertFalse(dispatch(guide, ACTION_UP, device = 8))
        assertFalse(dispatch(guide.copy(scan = 359), ACTION_UP))
        assertTrue(actions.isEmpty())
        assertTrue(dispatch(guide, ACTION_UP))
        assertFalse(dispatch(guide, ACTION_UP))
        assertFalse(dispatch(guide, ACTION_DOWN, repeat = 2))
        assertEquals(listOf(shortcut), actions)
    }

    @Test fun canceledAndClearedPressesCannotRunAnAction() {
        controls.save(RemoteLayout().assign(shortcut))
        assertTrue(dispatch(guide, ACTION_DOWN))
        assertTrue(dispatch(guide, ACTION_UP, canceled = true))
        assertFalse(dispatch(guide, ACTION_UP))
        assertTrue(dispatch(guide, ACTION_DOWN))
        presses.clear()
        assertFalse(dispatch(guide, ACTION_UP))
        assertTrue(actions.isEmpty())
    }

    @Test fun blockedOrDetachedLauncherLeavesNewKeysAloneAndDropsPendingActions() {
        controls.save(RemoteLayout().assign(shortcut))
        assertTrue(dispatch(guide, ACTION_DOWN))
        allowed = false
        assertTrue(dispatch(guide, ACTION_UP))
        assertFalse(dispatch(guide, ACTION_DOWN))
        assertFalse(dispatch(back, ACTION_DOWN))
        allowed = true
        assertTrue(dispatch(guide, ACTION_DOWN))
        controls.launcher = null
        assertTrue(dispatch(guide, ACTION_UP))
        assertFalse(dispatch(guide, ACTION_DOWN))
        assertTrue(actions.isEmpty())
        assertTrue(sent.isEmpty())
    }

    @Test fun mappedDirectionForwardsTheHoldIncludingRepeatsAndCanceledRelease() {
        controls.save(RemoteLayout().assign(shortcut.copy(action = RemoteAction.RIGHT)))
        assertTrue(dispatch(guide, ACTION_DOWN))
        assertTrue(dispatch(guide, ACTION_DOWN, elapsed = 400, repeat = 1))
        assertTrue(dispatch(guide, ACTION_UP, elapsed = 600, canceled = true))
        assertEquals(listOf(ACTION_DOWN, ACTION_DOWN, ACTION_UP), sent.map { it.action })
        assertEquals(listOf(0, 1, 0), sent.map { it.repeatCount })
        assertEquals(listOf(100L, 500L, 700L), sent.map { it.eventTime })
        assertTrue(sent.all { it.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && it.deviceId == 7 && it.downTime == 100L })
        assertTrue(sent.last().isCanceled)
        assertTrue(actions.isEmpty())
    }

    @Test fun openingThePickerDuringAHoldStopsMappedRepeats() {
        controls.save(RemoteLayout().assign(shortcut.copy(action = RemoteAction.RIGHT)))
        assertTrue(dispatch(guide, ACTION_DOWN))
        allowed = false
        assertTrue(dispatch(guide, ACTION_DOWN, repeat = 1))
        assertTrue(dispatch(guide, ACTION_UP))
        assertEquals(1, sent.count { it.action == ACTION_DOWN })
        assertFalse(sent.any { it.action == ACTION_UP && !it.isCanceled })
    }

    @Test fun holdingBackForThreeSecondsPausesWithoutRunningTheBackBindingOrLosingIt() {
        val remapped = shortcut.copy(button = RemoteButton.BACK, key = back)
        val layout = RemoteLayout().assign(remapped)
        controls.save(layout)
        assertTrue(dispatch(back, ACTION_DOWN))
        assertTrue(dispatch(back, ACTION_UP, elapsed = 2_999))
        assertEquals(listOf(remapped), actions)
        assertTrue(dispatch(back, ACTION_DOWN))
        assertTrue(dispatch(back, ACTION_UP, elapsed = 3_000, canceled = true))
        assertEquals(0, pauses)
        assertTrue(dispatch(back, ACTION_DOWN))
        assertTrue(dispatch(back, ACTION_UP, elapsed = 3_000))
        assertEquals(1, pauses)
        assertEquals(listOf(remapped), actions)
        assertEquals(layout.copy(enabled = false), load().layout)
        assertFalse(dispatch(back, ACTION_DOWN))
    }

    @Test fun unboundBackPassesThroughAndCanStillPauseBindings() {
        assertNull(launcher.handler(back))
        controls.save(RemoteLayout().assign(shortcut))
        assertFalse(dispatch(back, ACTION_DOWN))
        assertFalse(dispatch(back, ACTION_UP, elapsed = 100))
        launcher.watchBack(KeyEvent(100, 200, ACTION_UP, back.code, 0))
        assertEquals(0, pauses)
        launcher.watchBack(KeyEvent(100, 3100, ACTION_UP, back.code, 0))
        assertEquals(1, pauses)
        assertFalse(controls.layout.enabled)
    }

    @Test fun sceneRunsOnceOnReleaseInLauncherOrOverAnotherAppWithoutOpeningTheLauncher() {
        val scene = shortcut.copy(action = RemoteAction.SCENE, sceneKey = java.util.UUID.randomUUID().toString())
        controls.save(RemoteLayout().assign(scene))
        assertNull(scene.action.shellEvent())
        assertNull(scene.action.globalAction)
        dispatch(guide, ACTION_DOWN)
        dispatch(guide, ACTION_DOWN, repeat = 1)
        assertTrue(actions.isEmpty())
        dispatch(guide, ACTION_UP)
        assertEquals(listOf(scene), actions)
        controls.launcher = null
        val handler = requireNotNull(controls.overApp(guide, { pauses++ }) { actions += it })
        handler(KeyEvent(ACTION_DOWN, guide.code))
        handler(KeyEvent(100, 500, ACTION_DOWN, guide.code, 1))
        assertEquals(listOf(scene), actions)
        handler(KeyEvent(ACTION_UP, guide.code))
        assertEquals(listOf(scene, scene), actions)
        assertTrue(sent.isEmpty())
    }

    @Test fun otherAppsKeepTheOriginalKeyWhenAndroidCannotSendTheTarget() {
        controls.launcher = null
        val right = shortcut.copy(action = RemoteAction.RIGHT)
        controls.save(RemoteLayout().assign(right))
        fun press() = controls.overApp(guide, { pauses++ }) { actions += it }
        assertNull(press())
        controls.systemActions.value = setOf(requireNotNull(RemoteAction.RIGHT.globalAction))
        val handler = requireNotNull(press())
        handler(KeyEvent(ACTION_DOWN, guide.code))
        handler(KeyEvent(100, 500, ACTION_DOWN, guide.code, 1))
        handler(KeyEvent(ACTION_UP, guide.code))
        assertEquals(listOf(right, right), actions)
    }

    @Test fun otherAppsCanUseShortcutsWithoutSystemNavigationAndBackCanPauseThem() {
        controls.launcher = null
        val mappedBack = shortcut.copy(button = RemoteButton.BACK, key = back)
        controls.save(RemoteLayout().assign(shortcut).assign(mappedBack))
        fun press(key: RemoteKey) = controls.overApp(key, { pauses++ }) { actions += it }
        requireNotNull(press(guide))(KeyEvent(ACTION_UP, guide.code))
        requireNotNull(press(back))(KeyEvent(100, 3100, ACTION_UP, back.code, 0))
        assertEquals(1, pauses)
        assertEquals(listOf(shortcut), actions)
        assertNull(press(guide))
    }

    @Test fun releasingAfterCaptureEndsDoesNotReachTheOldOrNewListenerOrTheShortcut() {
        controls.save(RemoteLayout().assign(shortcut))
        val captured = mutableListOf<RemoteKey>()
        controls.listening = { error("The first capture closed") }
        assertTrue(dispatch(guide, ACTION_DOWN))
        controls.listening = { captured += it }
        assertTrue(dispatch(guide, ACTION_UP))
        assertTrue(captured.isEmpty())
        assertTrue(dispatch(guide, ACTION_DOWN))
        assertTrue(dispatch(guide, ACTION_DOWN, repeat = 1))
        assertTrue(captured.isEmpty())
        assertTrue(dispatch(guide, ACTION_UP))
        assertEquals(listOf(guide), captured)
        assertTrue(dispatch(guide, ACTION_DOWN))
        controls.listening = null
        assertTrue(dispatch(guide, ACTION_UP))
        assertEquals(listOf(guide), captured)
        assertTrue(actions.isEmpty())
    }
}
