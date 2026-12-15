package com.garulf.overwatch.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.crypto.KeyGenerator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ProtectedPreferencesTest {
    @Test fun migratesLegacyValuesWithoutReencryptingOnUnrelatedWrites() = runTest {
        val account = stringPreferencesKey("account")
        val theme = stringPreferencesKey("theme")
        val key = KeyGenerator.getInstance("AES").generateKey()
        val store = object : DataStore<Preferences> {
            override val data = MutableStateFlow(preferencesOf(account to "legacy"))
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                transform(data.value).also { data.value = it }
        }
        val prefs = ProtectedPreferences(store, listOf(account)) { SealedValue(it) { key } }
        assertEquals("legacy", prefs.data.first()[account])
        prefs.updateData { it }
        val stored = store.data.value[account]
        assertNotEquals("legacy", stored)
        prefs.edit { it[theme] = "blue" }
        assertEquals(stored, store.data.value[account])
        assertEquals("blue", store.data.value[theme])
        assertEquals("legacy", prefs.data.first()[account])
        prefs.edit { it[account] = "replacement" }
        assertNotEquals(stored, store.data.value[account])
        assertEquals("replacement", prefs.data.first()[account])
        prefs.edit { it.remove(account) }
        assertEquals(null, store.data.value[account])
    }
}
