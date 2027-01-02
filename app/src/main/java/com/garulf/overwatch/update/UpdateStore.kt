package com.garulf.overwatch.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

data class Rejection(val code: Int, val error: UpdateError)

data class PersonInstall(val code: Int, val pressedAt: Long)

enum class UpdateInterval(val minutes: Long, val label: String) {
    MINUTES_15(15, "15 minutes"),
    MINUTES_30(30, "30 minutes"),
    HOUR_1(60, "1 hour"),
    HOURS_3(180, "3 hours"),
    HOURS_6(360, "6 hours"),
    HOURS_12(720, "12 hours"),
    HOURS_24(1440, "24 hours"),
}

@Serializable
data class UpdatePrefs(
    val channel: UpdateChannel = UpdateChannel.STABLE,
    val autoInstall: Boolean = true,
    val interval: UpdateInterval = UpdateInterval.MINUTES_15,
)

private val CHANNEL = stringPreferencesKey("channel")
private val AUTO_INSTALL = booleanPreferencesKey("auto_install")
private val INTERVAL_MINUTES = longPreferencesKey("interval_minutes")
private val LAST_CHECKED = longPreferencesKey("last_checked")
private val AVAILABLE_NOTIFIED = stringSetPreferencesKey("available_notified")
private val DECLINED_CODE = intPreferencesKey("declined_code")
private val PERSON_INSTALL_CODE = intPreferencesKey("person_install_code")
private val PERSON_INSTALL_AT = longPreferencesKey("person_install_at")
private val UPDATE_UNANNOUNCED = booleanPreferencesKey("update_unannounced")
private val REJECTED_CODE = intPreferencesKey("rejected_code")
private val REJECTED_ERROR = stringPreferencesKey("rejected_error")

class UpdateStore(private val dataStore: DataStore<Preferences>) {
    val prefs: Flow<UpdatePrefs> = dataStore.data.map { it.toPrefs() }

    val updateUnannounced: Flow<Boolean> = dataStore.data.map { it[UPDATE_UNANNOUNCED] ?: false }.distinctUntilChanged()

    suspend fun setUpdateUnannounced(unannounced: Boolean) {
        dataStore.edit { it[UPDATE_UNANNOUNCED] = unannounced }
    }

    suspend fun setChannel(channel: UpdateChannel) {
        dataStore.edit { it[CHANNEL] = channel.name }
    }

    suspend fun setAutoInstall(on: Boolean) {
        dataStore.edit { it[AUTO_INSTALL] = on }
    }

    suspend fun setInterval(interval: UpdateInterval) {
        dataStore.edit { it[INTERVAL_MINUTES] = interval.minutes }
    }

    internal suspend fun followMainUser(main: UpdatePrefs) {
        applySync(prefs.first(), main)
    }

    internal suspend fun applySync(expected: UpdatePrefs, updated: UpdatePrefs) {
        if (expected == updated) return
        dataStore.edit { prefs ->
            check(prefs.toPrefs() == expected)
            if (updated.channel != expected.channel) prefs[CHANNEL] = updated.channel.name
            prefs[AUTO_INSTALL] = updated.autoInstall
            prefs[INTERVAL_MINUTES] = updated.interval.minutes
        }
    }

    suspend fun lastChecked(): Long? = read(LAST_CHECKED)

    suspend fun setLastChecked(at: Long) {
        dataStore.edit { it[LAST_CHECKED] = at }
    }

    suspend fun availableNotifiedAt(): Map<Int, Long> = decodeNotified(read(AVAILABLE_NOTIFIED).orEmpty())

    suspend fun setAvailableNotifiedAt(code: Int, at: Long) {
        dataStore.edit { prefs ->
            val updated = decodeNotified(prefs[AVAILABLE_NOTIFIED].orEmpty()) + (code to at)
            prefs[AVAILABLE_NOTIFIED] = updated.map { (c, t) -> "$c=$t" }.toSet()
        }
    }

    suspend fun declinedCode(): Int? = read(DECLINED_CODE)

    suspend fun setDeclinedCode(code: Int?) = write(DECLINED_CODE, code)

    suspend fun personInstall(): PersonInstall? {
        val prefs = dataStore.data.first()
        val code = prefs[PERSON_INSTALL_CODE] ?: return null
        return PersonInstall(code, prefs[PERSON_INSTALL_AT] ?: return null)
    }

    suspend fun setPersonInstall(press: PersonInstall?) {
        dataStore.edit {
            if (press == null) {
                it.remove(PERSON_INSTALL_CODE)
                it.remove(PERSON_INSTALL_AT)
            } else {
                it[PERSON_INSTALL_CODE] = press.code
                it[PERSON_INSTALL_AT] = press.pressedAt
            }
        }
    }

    suspend fun rejection(): Rejection? {
        val prefs = dataStore.data.first()
        val code = prefs[REJECTED_CODE] ?: return null
        val error = UpdateError.entries.firstOrNull { it.name == prefs[REJECTED_ERROR] } ?: return null
        return Rejection(code, error)
    }

    suspend fun setRejection(rejection: Rejection?) {
        dataStore.edit {
            if (rejection == null) {
                it.remove(REJECTED_CODE)
                it.remove(REJECTED_ERROR)
            } else {
                it[REJECTED_CODE] = rejection.code
                it[REJECTED_ERROR] = rejection.error.name
            }
        }
    }

    private suspend fun <T> read(key: Preferences.Key<T>): T? = dataStore.data.first()[key]

    private suspend fun write(key: Preferences.Key<Int>, value: Int?) {
        dataStore.edit { if (value == null) it.remove(key) else it[key] = value }
    }
}

private fun Preferences.toPrefs() = UpdatePrefs(
    channel = UpdateChannel.entries.firstOrNull { it.name == this[CHANNEL] } ?: UpdateChannel.STABLE,
    autoInstall = this[AUTO_INSTALL] ?: true,
    interval = UpdateInterval.entries.firstOrNull { it.minutes == this[INTERVAL_MINUTES] } ?: UpdateInterval.MINUTES_15,
)

private fun decodeNotified(entries: Set<String>): Map<Int, Long> = entries.mapNotNull { entry ->
    val (code, at) = entry.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
    val parsedCode = code.toIntOrNull() ?: return@mapNotNull null
    val parsedAt = at.toLongOrNull() ?: return@mapNotNull null
    parsedCode to parsedAt
}.toMap()
