package com.garulf.overwatch.web

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.search.SearchResult
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class PhoneRemoteTest {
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
