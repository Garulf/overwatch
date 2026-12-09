package com.garulf.overwatch.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

object SecretKeys {
    val PLEX_ACCOUNT_TOKEN = stringPreferencesKey("plex_account_token")
    val PLEX_SERVER_TOKEN = stringPreferencesKey("plex_server_token")

    val all: List<Preferences.Key<*>> = listOf(PLEX_ACCOUNT_TOKEN, PLEX_SERVER_TOKEN)
}

data class PlexSecrets(val accountToken: String, val serverToken: String) {
    override fun toString(): String = "PlexSecrets(accountToken=***, serverToken=***)"
}

class SecretStore(private val dataStore: DataStore<Preferences>) {
    val plex: Flow<PlexSecrets?> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs ->
            val account = prefs[SecretKeys.PLEX_ACCOUNT_TOKEN]
            val server = prefs[SecretKeys.PLEX_SERVER_TOKEN]
            if (account != null && server != null) PlexSecrets(account, server) else null
        }

    suspend fun setPlex(secrets: PlexSecrets?) {
        dataStore.edit { prefs ->
            if (secrets == null) {
                prefs.remove(SecretKeys.PLEX_ACCOUNT_TOKEN)
                prefs.remove(SecretKeys.PLEX_SERVER_TOKEN)
            } else {
                prefs[SecretKeys.PLEX_ACCOUNT_TOKEN] = secrets.accountToken
                prefs[SecretKeys.PLEX_SERVER_TOKEN] = secrets.serverToken
            }
        }
    }
}
