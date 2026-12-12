package com.garulf.overwatch.profile

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

object SessionKeys {
    val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
    val SCREEN_OFF_AT = longPreferencesKey("screen_off_at")
    val BOOT_COUNT = intPreferencesKey("boot_count")
    val PIN_FAILURES_JSON = stringPreferencesKey("pin_failures_json")
    val PICKER_OWED = booleanPreferencesKey("picker_owed")
}

@Serializable
data class PinFailures(val count: Int, val lockedUntil: Long)

data class WakeMarks(val screenOffAt: Long?, val bootCount: Int?)

private val failuresSerializer = MapSerializer(String.serializer(), PinFailures.serializer())

class ProfileSession(
    private val dataStore: DataStore<Preferences>,
    profiles: Flow<List<Profile>>,
    scope: CoroutineScope,
) {
    private val preferences: Flow<Preferences> = dataStore.data.catch { cause ->
        if (cause !is IOException) throw cause
        emit(emptyPreferences())
    }

    val active: StateFlow<ProfileId?> = combine(preferences.map { it[SessionKeys.ACTIVE_PROFILE_ID] }, profiles) { stored, list ->
        list.firstOrNull { it.id.value == stored }?.id ?: OWNER_PROFILE
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, null)

    suspend fun current(): ProfileId = active.filterNotNull().first()

    suspend fun setActive(id: ProfileId) {
        dataStore.edit { it[SessionKeys.ACTIVE_PROFILE_ID] = id.value }
    }

    suspend fun failures(id: ProfileId): PinFailures? = readFailures(preferences.first())[id.value]

    suspend fun setFailures(id: ProfileId, value: PinFailures?) {
        dataStore.edit { it.writeFailure(id, value) }
    }

    suspend fun forget(id: ProfileId) {
        dataStore.edit { prefs ->
            prefs.writeFailure(id, null)
            if (prefs[SessionKeys.ACTIVE_PROFILE_ID] == id.value) prefs[SessionKeys.ACTIVE_PROFILE_ID] = OWNER_PROFILE.value
        }
    }

    suspend fun markScreenOff(at: Long) {
        dataStore.edit { if (it[SessionKeys.SCREEN_OFF_AT] == null) it[SessionKeys.SCREEN_OFF_AT] = at }
    }

    suspend fun wakeMarks(): WakeMarks {
        val prefs = preferences.first()
        return WakeMarks(prefs[SessionKeys.SCREEN_OFF_AT], prefs[SessionKeys.BOOT_COUNT])
    }

    suspend fun clearWakeMarks(bootCount: Int) {
        dataStore.edit {
            it.remove(SessionKeys.SCREEN_OFF_AT)
            it[SessionKeys.BOOT_COUNT] = bootCount
        }
    }

    suspend fun settleWake(bootCount: Int, shouldShow: (WakeMarks) -> Boolean): Boolean {
        var show = false
        dataStore.edit {
            show = it[SessionKeys.PICKER_OWED] == true || shouldShow(WakeMarks(it[SessionKeys.SCREEN_OFF_AT], it[SessionKeys.BOOT_COUNT]))
            it.remove(SessionKeys.SCREEN_OFF_AT)
            it[SessionKeys.BOOT_COUNT] = bootCount
            if (show) it[SessionKeys.PICKER_OWED] = true
        }
        return show
    }

    private val accepted = MutableSharedFlow<ProfileId>(extraBufferCapacity = 1)
    val acceptedSelections = accepted.asSharedFlow()

    suspend fun acceptSelection(id: ProfileId) {
        dataStore.edit {
            it[SessionKeys.ACTIVE_PROFILE_ID] = id.value
            it.remove(SessionKeys.PICKER_OWED)
            it.remove(SessionKeys.SCREEN_OFF_AT)
        }
        accepted.emit(id)
    }

    suspend fun requirePicker() {
        dataStore.edit { it[SessionKeys.PICKER_OWED] = true }
    }

    suspend fun pickCompleted() {
        dataStore.edit { it.remove(SessionKeys.PICKER_OWED) }
    }

    private fun MutablePreferences.writeFailure(id: ProfileId, value: PinFailures?) {
        val updated = readFailures(this).toMutableMap()
        if (value == null) updated.remove(id.value) else updated[id.value] = value
        if (updated.isEmpty()) {
            remove(SessionKeys.PIN_FAILURES_JSON)
        } else {
            this[SessionKeys.PIN_FAILURES_JSON] = Json.encodeToString(failuresSerializer, updated)
        }
    }

    private fun readFailures(prefs: Preferences): Map<String, PinFailures> =
        prefs[SessionKeys.PIN_FAILURES_JSON]?.let {
            try {
                Json.decodeFromString(failuresSerializer, it)
            } catch (_: IllegalArgumentException) {
                null
            }
        }.orEmpty()
}
