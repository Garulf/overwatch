package com.garulf.overwatch.home.band

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class HomeRowsStore(private val data: DataStore<Preferences>) {
    private val json = Json { ignoreUnknownKeys = true }
    private fun layout(profile: ProfileId) = stringPreferencesKey("personal_layout:${profile.value}")
    private fun order(profile: ProfileId) = stringPreferencesKey("home_rows:${profile.value}")
    private fun hidden(profile: ProfileId) = stringSetPreferencesKey("hidden_rows:${profile.value}")
    private fun disabled(profile: ProfileId) = stringSetPreferencesKey("disabled_row_sources:${profile.value}")

    private fun read(prefs: Preferences, profile: ProfileId): HomeRows {
        val saved = prefs[order(profile)].orEmpty().split(',').mapNotNull { name ->
            BandRowKind.entries.firstOrNull { it.name == name }
        }
        val defaults = BandRowKind.standard
        val order = if (saved == defaults - setOf(BandRowKind.LIVE, BandRowKind.WATCH_LATER)) defaults
        else ((listOf(BandRowKind.LIVE) - saved.toSet()) + saved + defaults).distinct()
        val hiddenNames = prefs[hidden(profile)].orEmpty()
        val disabledNames = prefs[disabled(profile)].orEmpty()
        return HomeRows(
            layout = try {
                prefs[layout(profile)]?.let { json.decodeFromString<PersonalLayout>(it) } ?: PersonalLayout()
            } catch (_: SerializationException) {
                PersonalLayout()
            },
            order = order,
            hidden = BandRowKind.entries.filterTo(mutableSetOf()) { it.name in hiddenNames },
            disabled = RowSource.entries.filterTo(mutableSetOf()) { it.name in disabledNames },
        )
    }

    fun observe(profile: ProfileId): Flow<HomeRows> = data.data.catch {
        if (it !is IOException) throw it
        emit(emptyPreferences())
    }.map { read(it, profile) }.distinctUntilChanged()

    suspend fun update(profile: ProfileId, change: (HomeRows) -> HomeRows) {
        data.edit { prefs ->
            val next = change(read(prefs, profile))
            prefs[layout(profile)] = json.encodeToString(next.layout)
            prefs[order(profile)] = next.order.joinToString(",") { it.name }
            prefs[hidden(profile)] = next.hidden.mapTo(mutableSetOf()) { it.name }
            prefs[disabled(profile)] = next.disabled.mapTo(mutableSetOf()) { it.name }
        }
    }

    suspend fun forget(profile: ProfileId) {
        data.edit { prefs ->
            prefs.remove(layout(profile))
            prefs.remove(order(profile))
            prefs.remove(hidden(profile))
            prefs.remove(disabled(profile))
        }
    }
}
