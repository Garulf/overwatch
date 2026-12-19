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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal typealias ArtworkChoices = Map<String, Map<GridKind, String>>

internal fun validArtworkUrl(value: String) =
    value.length <= 2048 && value.all { it in '!'..'~' } && trustedImage(value)

internal data class ArtworkSlot(val item: String, val kind: GridKind) {
    val key get() = "${kind.name}:$item"

    companion object {
        fun parse(key: String): ArtworkSlot? {
            val name = key.substringBefore(':')
            val kind = GridKind.entries.find { it.name == name } ?: return null
            val item = key.substringAfter(':', "")
            return if (item.isEmpty()) null else ArtworkSlot(item, kind)
        }
    }
}

internal class ArtworkStore(private val data: DataStore<Preferences>) {
    fun observe(profile: ProfileId): Flow<ArtworkChoices> = data.data.catch {
        if (it !is IOException) throw it
        emit(emptyPreferences())
    }.map { prefs ->
        val choices = mutableMapOf<String, MutableMap<GridKind, String>>()
        for ((slot, value) in prefs.slots(profile)) {
            if (!validArtworkUrl(value)) continue
            choices.getOrPut(slot.item) { mutableMapOf() }[slot.kind] = value
        }
        choices
    }

    private fun Preferences.slots(profile: ProfileId): Sequence<Pair<ArtworkSlot, String>> {
        val prefix = prefix(profile)
        return asMap().asSequence().mapNotNull { (key, value) ->
            if (!key.name.startsWith(prefix) || value !is String) return@mapNotNull null
            val slot = ArtworkSlot.parse(key.name.removePrefix(prefix)) ?: return@mapNotNull null
            slot to value
        }
    }

    suspend fun snapshot(ids: Set<String>): Map<String, Map<ArtworkSlot, String>> {
        if (ids.isEmpty()) return emptyMap()
        // Sync must distinguish a missing entry from a failed read or a rejected URL.
        val prefs = data.data.first()
        return ids.associateWith { prefs.slots(ProfileId(it)).toMap() }
    }

    suspend fun applySync(profile: ProfileId, expected: Map<ArtworkSlot, String>, changes: Map<ArtworkSlot, String?>) {
        data.edit { prefs ->
            for ((slot, url) in changes) {
                require(url == null || validArtworkUrl(url))
                val key = stringPreferencesKey(prefix(profile) + slot.key)
                if (prefs[key] != expected[slot]) continue
                if (url == null) prefs.remove(key) else prefs[key] = url
            }
        }
    }

    suspend fun set(profile: ProfileId, item: String, kind: GridKind, url: String?) {
        require(url == null || validArtworkUrl(url))
        val key = stringPreferencesKey(prefix(profile) + ArtworkSlot(item, kind).key)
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
