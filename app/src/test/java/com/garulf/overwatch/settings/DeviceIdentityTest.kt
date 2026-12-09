package com.garulf.overwatch.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DeviceIdentityTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "device_identity.preferences_pb") }
    private fun dataStore() = PreferenceDataStoreFactory.create(produceFile = { file })

    @Test
    fun idIsCreatedOnceAndStable() = runBlocking {
        var created = 0
        val identity = DeviceIdentity(dataStore()) { created++; "00000000-0000-4000-8000-000000000000" }
        val first = identity.plexClientId()
        assertEquals(first, identity.plexClientId())
        assertEquals(1, created)
    }

    @Test
    fun idSurvivesNewInstance() = runBlocking {
        val store = dataStore()
        val first = DeviceIdentity(store) { "00000000-0000-4000-8000-000000000000" }.plexClientId()
        assertEquals(first, DeviceIdentity(store) { "ffffffff-0000-4000-8000-000000000000" }.plexClientId())
    }
}
