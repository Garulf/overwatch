package com.garulf.overwatch.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

private const val PREFIX = "sealed:v1:"

internal class ProtectedPreferences(
    private val store: DataStore<Preferences>,
    private val keys: List<Preferences.Key<String>>,
    private val codec: (String) -> SealedValue = { SealedValue("pref:$it") },
) : DataStore<Preferences> {

    override val data: Flow<Preferences> = store.data.map(::decode).flowOn(Dispatchers.IO)

    private var cached: Pair<Preferences, Preferences>? = null

    @Synchronized
    private fun decode(raw: Preferences): Preferences {
        cached?.let { if (it.first === raw) return it.second }
        val plain = raw.toMutablePreferences()
        for (key in keys) {
            val value = raw[key] ?: continue
            if (value.startsWith(PREFIX)) {
                plain[key] = codec(key.name).open(Base64.getDecoder().decode(value.removePrefix(PREFIX)))
            }
        }
        return plain.toPreferences().also { cached = raw to it }
    }

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
        val result = store.updateData { raw ->
            val current = decode(raw)
            val next = transform(current)
            val protected = next.toMutablePreferences()
            for (key in keys) {
                val value = next[key] ?: continue
                val old = raw[key]
                protected[key] = if (old != null && old.startsWith(PREFIX) && value == current[key]) old
                else PREFIX + Base64.getEncoder().encodeToString(codec(key.name).seal(value))
            }
            protected.toPreferences()
        }
        return decode(result)
    }
}
