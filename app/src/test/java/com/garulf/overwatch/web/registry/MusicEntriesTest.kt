package com.garulf.overwatch.web.registry

import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.settings.ui.MusicActions
import com.garulf.overwatch.settings.ui.SettingsActions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicEntriesTest {
    private val address = MutableStateFlow<String?>(null)
    private val attempts = mutableListOf<List<String>>()
    private var problem: String? = null
    private val entry = musicEntry()
    private val context = EntryContext(
        person = OWNER_PROFILE,
        actions = SettingsActions(
            {}, {}, {}, { emptyList() }, {}, {}, {},
            music = MusicActions(
                address = address,
                connect = { url, user, secret ->
                    attempts += listOf(url, user, secret)
                    if (problem == null) address.value = url
                    problem
                },
                disconnect = { address.value = null; null },
            ),
        ),
        settings = emptyFlow(),
        status = null,
        client = "phone",
        activeProfile = flowOf(OWNER_PROFILE),
    )

    private fun act(name: String, args: JsonObject = JsonObject(emptyMap())) = runBlocking { entry.actions.getValue(name)(context, args) }

    private fun login(user: String = " tv ", password: String = " pass ") = buildJsonObject {
        put("address", " http://10.0.0.5:8095 ")
        put("user", user)
        put("password", password)
    }

    @Test
    fun connectsAndDisconnects() {
        assertEquals(ActionResult.Ok(), act("connect", login()))
        assertEquals(ActionResult.Ok(), act("connect", login(user = "")))
        assertEquals(listOf(listOf("http://10.0.0.5:8095", "tv", " pass "), listOf("http://10.0.0.5:8095", "", " pass ")), attempts)
        assertEquals(buildJsonObject { put("connected", true) }, runBlocking { entry.read(context).first() })
        assertEquals(ActionResult.Ok(), act("disconnect"))
        assertEquals(buildJsonObject { put("connected", false) }, runBlocking { entry.read(context).first() })
    }

    @Test
    fun saysWhyItCouldNotConnect() {
        assertTrue(act("connect", login(password = "")) is ActionResult.Invalid)
        assertTrue(attempts.isEmpty())
        problem = "Wrong."
        assertEquals(ActionResult.Invalid("Wrong."), act("connect", login()))
    }
}
