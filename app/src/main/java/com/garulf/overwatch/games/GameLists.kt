package com.garulf.overwatch.games

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

data class GameLists(
    val favorites: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
)

internal class GameListsStore(private val data: DataStore<Preferences>) {
    private fun favorites(profile: ProfileId) = stringSetPreferencesKey("favorites:${profile.value}")
    private fun hidden(profile: ProfileId) = stringSetPreferencesKey("hidden:${profile.value}")

    fun observe(profile: ProfileId): Flow<GameLists> = data.data.catch {
        if (it !is IOException) throw it
        emit(emptyPreferences())
    }.map { prefs ->
        GameLists(prefs[favorites(profile)].orEmpty(), prefs[hidden(profile)].orEmpty())
    }.distinctUntilChanged()

    suspend fun favorite(profile: ProfileId, key: String, enabled: Boolean) {
        update(favorites(profile), key, enabled)
    }

    suspend fun hide(profile: ProfileId, key: String, enabled: Boolean) {
        require(key.startsWith("steam:") || key.startsWith("hostapp:"))
        update(hidden(profile), key, enabled)
    }

    private suspend fun update(list: Preferences.Key<Set<String>>, key: String, enabled: Boolean) {
        data.edit { prefs ->
            val previous = prefs[list].orEmpty()
            val next = if (enabled) previous + key else previous - key
            if (next.isEmpty()) prefs.remove(list) else prefs[list] = next
        }
    }

    suspend fun forget(profile: ProfileId) {
        data.edit { prefs ->
            prefs.remove(favorites(profile))
            prefs.remove(hidden(profile))
        }
    }
}
