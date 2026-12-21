package com.garulf.overwatch.web

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.search.SearchResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class PhoneRemoteTest {
    @Test fun onlyPressesAllowedButtonsOnTheUnblockedActiveProfile() = runTest {
        val presses = mutableListOf<RemoteAction>()
        var active = true
        var blocked = false
        val remote = PhoneRemote(OWNER_PROFILE, { active }, { blocked }, { null }, { emptyList() }, {}, presses::add)
        fun press(key: String, person: String = OWNER_PROFILE.value) = buildJsonObject {
            put("action", "press")
            put("person", person)
            put("key", key)
        }
        for (key in listOf("POWER", "OPEN_APP", "ANDROID_SETTINGS", "PROFILES", "23", "unknown")) {
            assertNull(remote.handle(press(key)))
        }
        assertNull(remote.handle(press("OK", "someone-else")))
        blocked = true
        assertNull(remote.handle(press("OK")))
        blocked = false
        active = false
        assertNull(remote.handle(press("OK")))
        active = true
        assertTrue(presses.isEmpty())
        for (button in phoneButtons) assertNotNull(remote.handle(press(button.name)))
        assertEquals(phoneButtons.toList(), presses)
    }

    @Test fun routesPlaybackButtonsOnlyToTheCurrentViewerWhileTheLauncherIsPaused() = runTest {
        var current = true
        val player = mutableListOf<RemoteAction>()
        val remote = PhoneRemote(
            OWNER_PROFILE, { false }, { false }, { null }, { emptyList() }, {},
            press = { error("Launcher paused") }, canBrowse = { current }, playerPress = player::add,
        )
        val press = buildJsonObject {
            put("person", OWNER_PROFILE.value)
            put("action", "press")
            put("key", "PLAY_PAUSE")
        }
        assertNotNull(remote.handle(press))
        current = false
        assertNull(remote.handle(press))
        assertEquals(listOf(RemoteAction.PLAY_PAUSE), player)
    }

    @Test fun reportsWhenTheActivityCannotAcceptInput() = runTest {
        val remote = PhoneRemote(OWNER_PROFILE, { true }, { false }, { null }, { emptyList() }, {}, { false })
        assertNull(remote.handle(buildJsonObject {
            put("person", OWNER_PROFILE.value)
            put("action", "press")
            put("key", "HOME")
        }))
    }

    @Test fun typesOnlyIntoTheActiveProfilesRegisteredField() = runTest {
        var typed = ""
        var field: ((String) -> Unit)? = { typed = it }
        val remote = PhoneRemote(OWNER_PROFILE, { true }, { true }, { field }, { emptyList() }, {})
        fun request(person: String, text: String) = buildJsonObject {
            put("action", "type")
            put("person", person)
            put("text", text)
        }
        assertNull(remote.handle(request("someone-else", "stale")))
        assertNull(remote.handle(request(OWNER_PROFILE.value, "hello\nworld")))
        assertNotNull(remote.handle(request(OWNER_PROFILE.value, "hello")))
        field = null
        assertNull(remote.handle(request(OWNER_PROFILE.value, "secret")))
        assertEquals("hello", typed)
    }

    @Test fun onlyOpensCurrentResultsWhileTheProfileRemainsActive() = runTest {
        val app = SearchResult.App(LaunchableApp("example", "main", "Example", true))
        var active = true
        var leave = false
        var opened = 0
        val remote = PhoneRemote(OWNER_PROFILE, { active }, { false }, { null }, {
            if (leave) active = false
            listOf(app)
        }, { opened++ })
        fun request(id: String) = buildJsonObject {
            put("action", "open")
            put("person", OWNER_PROFILE.value)
            put("text", "example")
            put("key", id)
        }
        assertNull(remote.handle(request("app:other")))
        assertNotNull(remote.handle(request("app:example")))
        leave = true
        assertNull(remote.handle(request("app:example")))
        assertEquals(1, opened)
    }
}
