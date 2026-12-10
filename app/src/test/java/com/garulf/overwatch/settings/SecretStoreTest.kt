package com.garulf.overwatch.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.garulf.overwatch.plex.PlexProfileTokens
import com.garulf.overwatch.steam.SteamApiKey
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SecretStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(produceFile = { File(folder.root, "secrets.preferences_pb") })
    }
    private val secrets = PlexSecrets("test-account-token", "test-server-token")

    @Test
    fun plexRoundTrip() = runBlocking {
        val store = SecretStore(dataStore)
        store.setPlex(secrets)
        assertEquals(secrets, store.plex.first())
    }

    @Test
    fun clearRemovesBoth() = runBlocking {
        val store = SecretStore(dataStore)
        store.setPlex(secrets)
        store.setPlex(null)
        assertNull(store.plex.first())
    }

    @Test
    fun steamKeyRoundTrip() = runBlocking {
        val store = SecretStore(dataStore)
        val key = SteamApiKey("00000000000000000000000000000000")
        store.setSteamApiKey(key)
        assertEquals(key, store.steamApiKey.first())
        store.setSteamApiKey(null)
        assertNull(store.steamApiKey.first())
    }

    @Test
    fun clearingSteamKeyKeepsPlex() = runBlocking {
        val store = SecretStore(dataStore)
        store.setPlex(secrets)
        store.setSteamApiKey(SteamApiKey("00000000000000000000000000000000"))
        store.setSteamApiKey(null)
        assertEquals(secrets, store.plex.first())
    }

    @Test
    fun secretsToStringRedacts() {
        val text = secrets.toString()
        assertFalse(text.contains("test-account-token"))
        assertFalse(text.contains("test-server-token"))
    }

    @Test
    fun partialSecretsReadAsNull() = runBlocking {
        dataStore.edit { it[SecretKeys.PLEX_ACCOUNT_TOKEN] = "test-account-token" }
        assertNull(SecretStore(dataStore).plex.first())
    }

    @Test
    fun profileTokensRoundTrip() = runBlocking {
        val store = SecretStore(dataStore)
        assertEquals(emptyMap<String, PlexProfileTokens>(), store.plexProfileTokens.first())
        val tokens = PlexProfileTokens("test-uuid-2", "test-user-token", "test-server-token-2")
        store.updatePlexProfileTokens { it + ("p00000001" to tokens) }
        assertEquals(mapOf("p00000001" to tokens), store.plexProfileTokens.first())
        store.updatePlexProfileTokens { it - "p00000001" }
        assertEquals(emptyMap<String, PlexProfileTokens>(), store.plexProfileTokens.first())
        assertNull(dataStore.data.first()[SecretKeys.PLEX_PROFILE_TOKENS_JSON])
    }

    @Test
    fun profileTokensToStringRedacted() {
        val text = PlexProfileTokens("test-uuid-2", "test-user-token", "test-server-token-2").toString()
        assertEquals("PlexProfileTokens(userUuid=test-uuid-2, userToken=***, serverToken=***)", text)
    }
}
