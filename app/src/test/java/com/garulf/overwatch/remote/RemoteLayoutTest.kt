package com.garulf.overwatch.remote

import android.view.KeyEvent
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class RemoteLayoutTest {
    private val onn = Binding(
        RemoteModel.ONN, RemoteButton.HOME, RemoteKey("onn", KeyEvent.KEYCODE_HOME, 102), RemoteAction.MENU,
    )
    private val chromecast = onn.copy(
        model = RemoteModel.CHROMECAST, key = onn.key.copy(descriptor = "chromecast"), action = RemoteAction.SEARCH,
    )

    @Test
    fun eachLayoutIncludesItsPhysicalButtonsAndAnOptionForOtherKeys() {
        val common = setOf(
            RemoteButton.UP, RemoteButton.DOWN, RemoteButton.LEFT, RemoteButton.RIGHT, RemoteButton.OK,
            RemoteButton.BACK, RemoteButton.HOME, RemoteButton.ASSISTANT, RemoteButton.YOUTUBE, RemoteButton.NETFLIX,
            RemoteButton.VOLUME_UP, RemoteButton.VOLUME_DOWN, RemoteButton.MUTE, RemoteButton.POWER, RemoteButton.EXTRA,
        )
        val onnVariants = setOf(
            RemoteButton.PROFILE, RemoteButton.DASHBOARD, RemoteButton.GUIDE, RemoteButton.FREE_TV,
            RemoteButton.STAR, RemoteButton.DISNEY, RemoteButton.PARAMOUNT, RemoteButton.HBO,
            RemoteButton.CHANNEL_UP, RemoteButton.CHANNEL_DOWN, RemoteButton.INPUT,
        )
        fun buttons(model: RemoteModel) = RemoteButton.entries.filter { it.availableOn(model) }.toSet()

        assertEquals(common + onnVariants, buttons(RemoteModel.ONN))
        assertEquals(common + RemoteButton.INPUT, buttons(RemoteModel.CHROMECAST))
        assertEquals(common + RemoteButton.STAR, buttons(RemoteModel.STREAMER))
    }

    @Test
    fun learningANewKeyForANamedButtonReplacesItsPreviousAssignment() {
        val replacement = onn.copy(key = onn.key.copy(scan = 172), action = RemoteAction.QUICK)
        val layout = RemoteLayout().assign(onn).assign(replacement)
        assertEquals(listOf(replacement), layout.bindings)
    }

    @Test
    fun theSameKeyCodeAndScanOnDifferentRemotesCanHaveDifferentActions() {
        val layout = RemoteLayout().assign(onn).assign(chromecast)
        assertEquals(listOf(onn, chromecast), layout.bindings)
        assertEquals(listOf(chromecast), layout.clear(onn).bindings)
    }

    @Test
    fun matchingASyncedKeySkipsAmbiguousSignalsAndRemotesKnownToBeAnotherModel() {
        val portable = onn.copy(key = onn.key.copy(descriptor = ""))
        val other = chromecast.copy(key = portable.key)
        val layout = RemoteLayout().assign(portable)
        assertEquals(portable, layout.resolve(onn.key))
        assertNull(layout.assign(other).resolve(onn.key))
        val back = chromecast.copy(button = RemoteButton.BACK, key = RemoteKey("chromecast", KeyEvent.KEYCODE_BACK, 158))
        assertNull(layout.assign(back).resolve(chromecast.key))
        assertEquals(chromecast, layout.assign(chromecast).resolve(chromecast.key))
    }

    @Test
    fun learningTheSamePhysicalKeyUnderAnotherModelMovesItsBinding() {
        val moved = chromecast.copy(key = onn.key)
        val layout = RemoteLayout().assign(onn).assign(chromecast).assign(moved)
        assertEquals(listOf(moved), layout.bindings)
    }

    @Test
    fun extraButtonsWithOnlyScanCodesAreIndependent() {
        val first = onn.copy(button = RemoteButton.EXTRA, key = RemoteKey("onn", KeyEvent.KEYCODE_UNKNOWN, 601))
        val second = first.copy(key = first.key.copy(scan = 602), action = RemoteAction.NONE)
        val layout = RemoteLayout().assign(first).assign(second)
        assertEquals(listOf(first, second), layout.bindings)
        assertEquals(listOf(first), layout.clear(second).bindings)
    }

    @Test
    fun resetOnlyClearsTheSelectedModel() {
        val extra = chromecast.copy(button = RemoteButton.EXTRA, key = chromecast.key.copy(scan = 704))
        val layout = RemoteLayout(model = RemoteModel.CHROMECAST, enabled = false)
            .assign(onn).assign(chromecast).assign(extra)
        assertEquals(RemoteLayout(RemoteModel.CHROMECAST, listOf(onn), enabled = false), layout.reset())
    }

    @Test
    fun assignmentRejectsUnsupportedButtonsAndInvalidAppTargets() {
        val layout = RemoteLayout()
        assertThrows(IllegalArgumentException::class.java) {
            layout.assign(chromecast.copy(button = RemoteButton.CHANNEL_UP))
        }
        assertThrows(IllegalArgumentException::class.java) {
            layout.assign(onn.copy(action = RemoteAction.OPEN_APP, packageName = " "))
        }
        assertThrows(IllegalArgumentException::class.java) {
            layout.assign(onn.copy(packageName = "org.example.player"))
        }
    }

    @Test
    fun scenesAcceptOnlyLocalReferencesAndAreNeverPortableCommands() {
        val scene = onn.copy(action = RemoteAction.SCENE, sceneKey = java.util.UUID.randomUUID().toString())
        assertEquals(listOf(scene), RemoteLayout().assign(scene).bindings)
        for (invalid in listOf(
            scene.copy(sceneKey = null),
            scene.copy(sceneKey = "scene.movie"),
            scene.copy(sceneKey = "https://example.invalid"),
            scene.copy(packageName = "org.example"),
            scene.copy(action = RemoteAction.HOME),
        )) {
            assertThrows(IllegalArgumentException::class.java) { RemoteLayout().assign(invalid) }
        }
        assertThrows(IllegalArgumentException::class.java) { validateBindings(listOf(scene.copy(key = onn.key.copy(descriptor = "")))) }
    }

    @Test
    fun appAssignmentsAndLayoutPreferencesSurviveJsonRoundTrip() {
        val layout = RemoteLayout(model = RemoteModel.CHROMECAST, enabled = false)
            .assign(onn).assign(chromecast.copy(action = RemoteAction.OPEN_APP, packageName = "org.example.player"))
        assertEquals(layout, Json.decodeFromString<RemoteLayout>(Json.encodeToString(layout)))
    }
}
