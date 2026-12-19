package com.garulf.overwatch.activity

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.profile.ProfileId
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val HISTORY_DAYS = 30

@Serializable
internal data class DailyTotals(val watchMs: Long = 0, val launches: Map<String, Int> = emptyMap())

@Serializable
internal data class LocalActivity(val enabledAt: Long, val days: Map<Long, DailyTotals> = emptyMap())

internal class ActivityStore(
    private val data: DataStore<Preferences>,
    private val viewer: () -> ProfileId?,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private fun key(profile: ProfileId) = stringPreferencesKey("activity:${profile.value}")

    private fun Preferences.read(profile: ProfileId): LocalActivity? = this[key(profile)]?.let {
        try {
            Json.decodeFromString<LocalActivity>(it)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun observe(profile: ProfileId): Flow<LocalActivity?> =
        data.data.map { it.read(profile) }
            .onStart { update(profile, now()) }
            .distinctUntilChanged()

    suspend fun setEnabled(profile: ProfileId, enabled: Boolean) {
        data.edit { prefs ->
            if (viewer() != profile) return@edit
            if (!enabled) prefs.remove(key(profile))
            else if (prefs.read(profile) == null) prefs[key(profile)] = Json.encodeToString(LocalActivity(now()))
        }
    }

    suspend fun forget(profile: ProfileId) {
        data.edit { it.remove(key(profile)) }
    }

    suspend fun recordLaunch(profile: ProfileId, packageName: String, at: Long) {
        update(profile, at) { days, zone ->
            val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()
            val old = days[day] ?: DailyTotals()
            val count = old.launches.getOrDefault(packageName, 0) + 1
            days[day] = old.copy(launches = old.launches + (packageName to count))
        }
    }

    suspend fun recordPlayback(profile: ProfileId, endAt: Long, elapsedMs: Long) {
        if (elapsedMs !in 1L..MAX_INTERVAL_MS) return
        update(profile, endAt - elapsedMs) { days, zone ->
            // Only the monotonic timer supplies duration. Wall time locates this short interval on the calendar.
            var start = endAt - elapsedMs
            while (start < endAt) {
                val date = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
                val midnight = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val end = minOf(endAt, midnight)
                val day = date.toEpochDay()
                val old = days[day] ?: DailyTotals()
                days[day] = old.copy(watchMs = old.watchMs + (end - start))
                start = end
            }
        }
    }

    private suspend fun update(
        profile: ProfileId,
        from: Long,
        change: (MutableMap<Long, DailyTotals>, ZoneId) -> Unit = { _, _ -> },
    ) {
        data.edit { prefs ->
            val current = prefs.read(profile) ?: return@edit
            if (from < current.enabledAt || viewer() != profile) return@edit
            val localZone = zone()
            val today = Instant.ofEpochMilli(now()).atZone(localZone).toLocalDate().toEpochDay()
            val days = current.days.toMutableMap()
            change(days, localZone)
            days.keys.retainAll { it in (today - HISTORY_DAYS + 1)..today }
            if (days != current.days) prefs[key(profile)] = Json.encodeToString(current.copy(days = days))
        }
    }
}
