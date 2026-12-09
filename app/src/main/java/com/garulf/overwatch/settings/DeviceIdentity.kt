package com.garulf.overwatch.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.UUID

private val PLEX_CLIENT_ID = stringPreferencesKey("plex_client_id")

class DeviceIdentity(
    private val dataStore: DataStore<Preferences>,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    @Volatile
    var cachedPlexClientId: String? = null
        private set

    suspend fun plexClientId(): String {
        cachedPlexClientId?.let { return it }
        val prefs = dataStore.edit { if (it[PLEX_CLIENT_ID] == null) it[PLEX_CLIENT_ID] = newId() }
        return checkNotNull(prefs[PLEX_CLIENT_ID]).also { cachedPlexClientId = it }
    }
}
