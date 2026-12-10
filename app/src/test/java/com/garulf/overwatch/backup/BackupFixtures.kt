package com.garulf.overwatch.backup

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.core.DataStore
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.plex.play.PlayDefaultStore
import com.garulf.overwatch.plex.play.PlayOption
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class FakePlayDefaultStore(initial: List<PlayDefaultEntity> = emptyList()) : PlayDefaultStore {
    var defaults: List<PlayDefaultEntity> = initial

    override fun observe(profileId: String, itemKey: String): Flow<PlayOption?> =
        flowOf(defaults.firstOrNull { it.profileId == profileId && it.itemKey == itemKey }?.let { PlayOption.valueOf(it.option) })

    override suspend fun set(profileId: String, itemKey: String, option: PlayOption) {
        replaceProfile(
            profileId,
            defaults.filter { it.profileId == profileId && it.itemKey != itemKey } + PlayDefaultEntity(profileId, itemKey, option.name),
        )
    }

    override suspend fun all(): List<PlayDefaultEntity> = defaults

    override suspend fun replaceProfile(profileId: String, defaults: List<PlayDefaultEntity>) {
        this.defaults = this.defaults.filter { it.profileId != profileId } + defaults
    }
}

class FakeAppPrefStore(initial: List<AppPref> = emptyList()) : AppPrefStore {
    var prefs: List<AppPref> = initial

    override suspend fun all(): List<AppPref> = prefs

    override suspend fun replaceProfile(profileId: String, prefs: List<AppPref>) {
        this.prefs = this.prefs.filter { it.profileId != profileId } + prefs
    }
}

fun dataStore(dir: File, name: String): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(produceFile = { File(dir, "$name.preferences_pb") })

fun secretStore(dataStore: DataStore<Preferences>) = SecretStore(dataStore)

fun settingsStore(dataStore: DataStore<Preferences>) = SettingsStore(dataStore, TemperatureUnit.FAHRENHEIT)

class RecordingEraser : com.garulf.overwatch.profile.ProfileEraser {
    val erased = mutableListOf<String>()

    override suspend fun erase(id: com.garulf.overwatch.profile.ProfileId) {
        erased += id.value
    }
}
