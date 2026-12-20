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
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

object SessionKeys {
    val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
    val SCREEN_OFF_AT = longPreferencesKey("screen_off_at")
    val BOOT_COUNT = intPreferencesKey("boot_count")
    val PIN_FAILURES_JSON = stringPreferencesKey("pin_failures_json")
    val PICKER_OWED = booleanPreferencesKey("picker_owed")
    val GUEST_RETURN = booleanPreferencesKey("guest_return")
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

    private val selection = combine(preferences, profiles) { prefs, list ->
        val stored = prefs[SessionKeys.ACTIVE_PROFILE_ID]
        val id = list.firstOrNull { it.id.value == stored }?.id ?: OWNER_PROFILE
        val guest = prefs[SessionKeys.GUEST_RETURN] == true
        val ownerHasPin = list.any { it.id.isOwner && it.hasPin }
        val rules = if (guest || !ownerHasPin) null else prefs.rules(id)
        val restricted = guest || (!id.isOwner && prefs[kidsKey(id)] != null)
        Triple(id, restricted, rules)
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .shareIn(scope, SharingStarted.Eagerly, replay = 1)

    // Workers and the picker still need the saved selection. Personal UI and controls must wait for re-entry.
    val active: StateFlow<ProfileId?> = selection.map { it.first }.stateIn(scope, SharingStarted.Eagerly, null)
    internal val personal: StateFlow<ProfileId?> = selection.map { (id, restricted) -> id.takeUnless { restricted } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    internal val child = selection.map { (id, _, rules) -> rules?.let { ChildSession(id, it) } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    internal fun kids(id: ProfileId) = preferences.map { it.rules(id) }.distinctUntilChanged()
    internal suspend fun hasKids() = preferences.first().asMap().keys.any { it.name.startsWith("kids.") }

    internal suspend fun editKids(id: ProfileId, update: (KidsRules?) -> KidsRules?) {
        require(!id.isOwner)
        dataStore.edit { prefs ->
            val rules = update(prefs.rules(id))
            if (rules == null) prefs.remove(kidsKey(id)) else prefs[kidsKey(id)] = Json.encodeToString(rules)
        }
    }

    private val wakeChecked = kotlinx.coroutines.flow.MutableStateFlow(false)
    private val unlocked = combine(preferences, wakeChecked) { prefs, ready ->
        prefs.takeIf {
            ready && prefs[SessionKeys.PICKER_OWED] != true && prefs[SessionKeys.SCREEN_OFF_AT] == null
        }
    }
    internal val confirmed = combine(unlocked, profiles) { prefs, people ->
        val target = prefs?.get(SessionKeys.ACTIVE_PROFILE_ID)
        people.singleOrNull { it.id.value == target && prefs?.rules(it.id) == null }?.id
    }.stateIn(scope, SharingStarted.Eagerly, null)

    internal val localViewer = combine(unlocked, profiles) { prefs, people ->
        if (prefs == null) return@combine null
        val target = prefs[SessionKeys.ACTIVE_PROFILE_ID]
        if (target != null) return@combine people.singleOrNull { it.id.value == target && prefs.rules(it.id) == null }?.id
        if (prefs[SessionKeys.BOOT_COUNT] == null) return@combine null
        people.singleOrNull()?.takeIf { it.id.isOwner && !it.hasPin }?.id
    }.stateIn(scope, SharingStarted.Eagerly, null)

    internal val managedReady = unlocked.map { it?.get(SessionKeys.BOOT_COUNT) != null }
        .stateIn(scope, SharingStarted.Eagerly, false)

    suspend fun current(): ProfileId = active.filterNotNull().first()

    internal suspend fun confirmCurrent(id: ProfileId) {
        if (active.value != id) return
        dataStore.edit {
            if (it[SessionKeys.ACTIVE_PROFILE_ID] == null && it[SessionKeys.SCREEN_OFF_AT] == null) {
                it[SessionKeys.ACTIVE_PROFILE_ID] = id.value
            }
        }
    }

    suspend fun setActive(id: ProfileId) {
        dataStore.edit { it[SessionKeys.ACTIVE_PROFILE_ID] = id.value }
    }

    suspend fun failures(id: ProfileId): PinFailures? = readFailures(preferences.first())[id.value]

    suspend fun setFailures(id: ProfileId, value: PinFailures?) {
        dataStore.edit { it.writeFailure(id, value) }
    }

    suspend fun forget(id: ProfileId) {
        if (active.value == id) wakeChecked.value = false
        dataStore.edit { prefs ->
            prefs.remove(kidsKey(id))
            prefs.writeFailure(id, null)
            if (prefs[SessionKeys.ACTIVE_PROFILE_ID] == id.value) prefs[SessionKeys.ACTIVE_PROFILE_ID] = OWNER_PROFILE.value
        }
    }

    suspend fun markScreenOff(at: Long) {
        wakeChecked.value = false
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
        wakeChecked.value = true
        return show
    }

    private val accepted = MutableSharedFlow<ProfileId>(extraBufferCapacity = 1)
    val acceptedSelections = accepted.asSharedFlow()

    suspend fun acceptSelection(id: ProfileId) {
        dataStore.edit {
            it[SessionKeys.ACTIVE_PROFILE_ID] = id.value
            it.clearPicker()
            it.remove(SessionKeys.SCREEN_OFF_AT)
        }
        wakeChecked.value = true
        accepted.emit(id)
    }

    internal suspend fun startGuest() {
        dataStore.edit {
            it[SessionKeys.PICKER_OWED] = true
            it[SessionKeys.GUEST_RETURN] = true
        }
        personal.first { it == null }
        localViewer.first { it == null }
        confirmed.first { it == null }
    }

    suspend fun requirePicker() {
        dataStore.edit { it[SessionKeys.PICKER_OWED] = true }
    }

    suspend fun pickCompleted() {
        dataStore.edit { it.clearPicker() }
    }

    private fun MutablePreferences.clearPicker() {
        remove(SessionKeys.PICKER_OWED)
        remove(SessionKeys.GUEST_RETURN)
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
