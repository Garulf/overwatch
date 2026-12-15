package com.garulf.overwatch.games

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

internal typealias ArtworkChoices = Map<String, Map<GridKind, String>>

internal class ArtworkStore(private val data: DataStore<Preferences>) {
    fun observe(profile: ProfileId): Flow<ArtworkChoices> = data.data.catch {
        if (it !is IOException) throw it
        emit(emptyPreferences())
    }.map { prefs ->
        val choices = mutableMapOf<String, MutableMap<GridKind, String>>()
        val prefix = prefix(profile)
        for ((key, value) in prefs.asMap()) {
            if (!key.name.startsWith(prefix) || value !is String || !trustedImage(value)) continue
            val slot = key.name.removePrefix(prefix)
            val kind = GridKind.entries.find { it.name == slot.substringBefore(':') } ?: continue
            choices.getOrPut(slot.substringAfter(':')) { mutableMapOf() }[kind] = value
        }
        choices
    }

    suspend fun set(profile: ProfileId, item: String, kind: GridKind, url: String?) {
        require(url == null || trustedImage(url))
        val key = stringPreferencesKey("${prefix(profile)}${kind.name}:$item")
        data.edit { prefs ->
            if (url == null) prefs.remove(key) else prefs[key] = url
        }
    }

    suspend fun forget(profile: ProfileId) {
        val prefix = prefix(profile)
        data.edit { prefs ->
            prefs.asMap().keys.filter { it.name.startsWith(prefix) }.forEach { prefs.remove(it) }
        }
    }

    private fun prefix(profile: ProfileId) = "${profile.value.length}:${profile.value}:"
}
