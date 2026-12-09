package com.garulf.overwatch.backup

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.core.DataStore
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.settings.TemperatureUnit
import java.io.File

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
