package com.garulf.overwatch.web

import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.web.registry.text
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OtherAppsRemoteTest {
    private val audioButtons = setOf(
        RemoteAction.PLAY_PAUSE, RemoteAction.PREVIOUS, RemoteAction.NEXT,
        RemoteAction.VOLUME_DOWN, RemoteAction.MUTE, RemoteAction.VOLUME_UP,
    )
    private val navigation = mutableListOf<RemoteAction>()
    private val audio = mutableListOf<RemoteAction>()
    private var viewer: ProfileId? = OWNER_PROFILE
    private var available = true
    private var homeButton: ((RemoteAction) -> Boolean)? = navigation::add
    private val remote = OtherAppsRemote(
        viewer = { viewer },
        available = { available },
        audio = { it in audioButtons && audio.add(it) },
        homeButton = { homeButton },
    )

    private fun press(key: String, person: String? = OWNER_PROFILE.value, action: String = "press") =
        remote.handle(buildJsonObject {
            put("action", action)
            person?.let { put("person", it) }
            put("key", key)
        })

    private fun JsonObject?.sent() = this!!.getValue("sent").jsonPrimitive.boolean

    @Test
    fun sendsEveryPhoneButton() {
        for (button in phoneButtons) assertTrue(button.name, press(button.name).sent())
        assertEquals(phoneButtons.filter { it in audioButtons }, audio)
        assertEquals(phoneButtons.filter { it !in audioButtons }, navigation)
    }

    @Test
    fun refusesOtherPeopleActionsAndButtons() {
        assertNull(press("OK", person = "someone-else"))
        assertNull(press("OK", action = "type"))
        for (key in listOf("POWER", "OPEN_APP", "ANDROID_SETTINGS", "PROFILES", "unknown")) assertNull(press(key))
        available = false
        assertNull(press("OK"))
        assertNull(press("VOLUME_UP"))
        assertTrue(navigation.isEmpty() && audio.isEmpty())
    }

    @Test
    fun refusesWhileNobodyIsSignedIn() {
        viewer = null
        assertNull(press("OK"))
        assertNull(press("OK", person = null))
        assertTrue(navigation.isEmpty())
    }

    @Test
    fun asksForTheHomeButtonServiceOnlyToNavigate() {
        homeButton = null
        val reply = press("LEFT")
        assertFalse(reply.sent())
        assertEquals(HOME_BUTTON_NEEDED, reply!!.text("help"))
        assertTrue(press("VOLUME_UP").sent())
    }

    @Test
    fun reportsButtonsAndroidCannotSend() {
        homeButton = { false }
        val reply = press("LEFT")
        assertFalse(reply.sent())
        assertEquals(BUTTON_UNAVAILABLE, reply!!.text("help"))
    }
}
