package com.garulf.overwatch.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.games.GridKey
import com.garulf.overwatch.plex.PlexProfileTokens
import com.garulf.overwatch.steam.SteamApiKey
import com.garulf.overwatch.youtube.oauth.GoogleOAuthClient
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

object SecretKeys {
    val PLEX_ACCOUNT_TOKEN = stringPreferencesKey("plex_account_token")
    val PLEX_SERVER_TOKEN = stringPreferencesKey("plex_server_token")

    val STEAM_API_KEY = stringPreferencesKey("steam_api_key")
    val GRID_API_KEY = stringPreferencesKey("steamgriddb_api_key")

    val PLEX_PROFILE_TOKENS_JSON = stringPreferencesKey("plex_profile_tokens_json")

    val YOUTUBE_OAUTH_CLIENT_JSON = stringPreferencesKey("youtube_oauth_client_json")
    val YOUTUBE_PROFILE_TOKENS_JSON = stringPreferencesKey("youtube_profile_tokens_json")

    val all: List<Preferences.Key<String>> = listOf(
        PLEX_ACCOUNT_TOKEN, PLEX_SERVER_TOKEN, STEAM_API_KEY, GRID_API_KEY, PLEX_PROFILE_TOKENS_JSON, YOUTUBE_OAUTH_CLIENT_JSON,
        YOUTUBE_PROFILE_TOKENS_JSON,
    )
}

private val profileTokensSerializer = MapSerializer(String.serializer(), PlexProfileTokens.serializer())
private val youtubeAccountsSerializer = MapSerializer(String.serializer(), YouTubeAccount.serializer())

data class PlexSecrets(val accountToken: String, val serverToken: String) {
    override fun toString(): String = "PlexSecrets(accountToken=***, serverToken=***)"
}

internal data class SyncSecrets(
    val plex: PlexSecrets?,
    val plexUsers: Map<String, PlexProfileTokens>,
    val steamKey: String?,
    val gridKey: String?,
    val youtubeClient: GoogleOAuthClient?,
    val youtubeAccounts: Map<String, YouTubeAccount>,
) {
    override fun toString(): String = "SyncSecrets(***)"
}

class SecretStore(private val dataStore: DataStore<Preferences>) {
    internal suspend fun secretsForSync(): SyncSecrets = snapshot(dataStore.data.first())

    internal suspend fun applySync(expected: SyncSecrets, updated: SyncSecrets) {
        if (expected == updated) return
        dataStore.edit { prefs ->
            check(snapshot(prefs) == expected)
            fun put(key: Preferences.Key<String>, value: String?) {
                if (value == null) prefs.remove(key) else prefs[key] = value
            }
            put(SecretKeys.PLEX_ACCOUNT_TOKEN, updated.plex?.accountToken)
            put(SecretKeys.PLEX_SERVER_TOKEN, updated.plex?.serverToken)
            put(SecretKeys.PLEX_PROFILE_TOKENS_JSON, updated.plexUsers.takeIf { it.isNotEmpty() }?.let {
                Json.encodeToString(profileTokensSerializer, it)
            })
            put(SecretKeys.STEAM_API_KEY, updated.steamKey)
            put(SecretKeys.GRID_API_KEY, updated.gridKey)
            put(SecretKeys.YOUTUBE_OAUTH_CLIENT_JSON, updated.youtubeClient?.let { Json.encodeToString(it) })
            put(SecretKeys.YOUTUBE_PROFILE_TOKENS_JSON, updated.youtubeAccounts.takeIf { it.isNotEmpty() }?.let {
                Json.encodeToString(youtubeAccountsSerializer, it)
            })
        }
    }

    private fun snapshot(prefs: Preferences): SyncSecrets {
        val account = prefs[SecretKeys.PLEX_ACCOUNT_TOKEN]
        val server = prefs[SecretKeys.PLEX_SERVER_TOKEN]
        return SyncSecrets(
            if (account != null && server != null) PlexSecrets(account, server) else null,
            prefs[SecretKeys.PLEX_PROFILE_TOKENS_JSON]?.let { Json.decodeFromString(profileTokensSerializer, it) }.orEmpty(),
            prefs[SecretKeys.STEAM_API_KEY],
            prefs[SecretKeys.GRID_API_KEY],
            prefs[SecretKeys.YOUTUBE_OAUTH_CLIENT_JSON]?.let { Json.decodeFromString(GoogleOAuthClient.serializer(), it) },
            prefs[SecretKeys.YOUTUBE_PROFILE_TOKENS_JSON]?.let { Json.decodeFromString(youtubeAccountsSerializer, it) }.orEmpty(),
        )
    }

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

    internal val gridApiKey: Flow<GridKey?> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it[SecretKeys.GRID_API_KEY]?.let(::GridKey) }

    internal suspend fun setGridApiKey(key: GridKey?) {
        dataStore.edit { prefs ->
            if (key == null) prefs.remove(SecretKeys.GRID_API_KEY) else prefs[SecretKeys.GRID_API_KEY] = key.value
        }
    }

    val steamApiKey: Flow<SteamApiKey?> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> prefs[SecretKeys.STEAM_API_KEY]?.let(::SteamApiKey) }

    suspend fun setSteamApiKey(key: SteamApiKey?) {
        dataStore.edit { prefs ->
            if (key == null) prefs.remove(SecretKeys.STEAM_API_KEY) else prefs[SecretKeys.STEAM_API_KEY] = key.value
        }
    }

    val plexProfileTokens: Flow<Map<String, PlexProfileTokens>> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> readProfileTokens(prefs) }

    suspend fun updatePlexProfileTokens(transform: (Map<String, PlexProfileTokens>) -> Map<String, PlexProfileTokens>) {
        dataStore.edit { prefs ->
            val updated = transform(readProfileTokens(prefs))
            if (updated.isEmpty()) {
                prefs.remove(SecretKeys.PLEX_PROFILE_TOKENS_JSON)
            } else {
                prefs[SecretKeys.PLEX_PROFILE_TOKENS_JSON] = Json.encodeToString(profileTokensSerializer, updated)
            }
        }
    }

    private fun readProfileTokens(prefs: Preferences): Map<String, PlexProfileTokens> =
        prefs[SecretKeys.PLEX_PROFILE_TOKENS_JSON]
            ?.let { runCatching { Json.decodeFromString(profileTokensSerializer, it) }.getOrNull() }
            .orEmpty()

    val youtubeClient: Flow<GoogleOAuthClient?> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs ->
            prefs[SecretKeys.YOUTUBE_OAUTH_CLIENT_JSON]
                ?.let { runCatching { Json.decodeFromString(GoogleOAuthClient.serializer(), it) }.getOrNull() }
        }

    suspend fun setYouTubeClient(client: GoogleOAuthClient?) {
        dataStore.edit { prefs ->
            if (client == null) {
                prefs.remove(SecretKeys.YOUTUBE_OAUTH_CLIENT_JSON)
            } else {
                prefs[SecretKeys.YOUTUBE_OAUTH_CLIENT_JSON] = Json.encodeToString(GoogleOAuthClient.serializer(), client)
            }
        }
    }

    val youtubeAccounts: Flow<Map<String, YouTubeAccount>> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> readYouTubeAccounts(prefs) }

    suspend fun updateYouTubeAccounts(transform: (Map<String, YouTubeAccount>) -> Map<String, YouTubeAccount>) {
        dataStore.edit { prefs ->
            val updated = transform(readYouTubeAccounts(prefs))
            if (updated.isEmpty()) {
                prefs.remove(SecretKeys.YOUTUBE_PROFILE_TOKENS_JSON)
            } else {
                prefs[SecretKeys.YOUTUBE_PROFILE_TOKENS_JSON] = Json.encodeToString(youtubeAccountsSerializer, updated)
            }
        }
    }

    private fun readYouTubeAccounts(prefs: Preferences): Map<String, YouTubeAccount> =
        prefs[SecretKeys.YOUTUBE_PROFILE_TOKENS_JSON]
            ?.let { runCatching { Json.decodeFromString(youtubeAccountsSerializer, it) }.getOrNull() }
            .orEmpty()
}
