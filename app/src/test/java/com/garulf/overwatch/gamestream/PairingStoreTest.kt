package com.garulf.overwatch.gamestream

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.garulf.overwatch.backup.BackupCodec
import com.garulf.overwatch.backup.BackupService
import com.garulf.overwatch.backup.FakeAppPrefStore
import com.garulf.overwatch.backup.FakePlayDefaultStore
import com.garulf.overwatch.backup.dataStore
import com.garulf.overwatch.backup.secretStore
import com.garulf.overwatch.backup.settingsStore
import com.garulf.overwatch.settings.SecretKeys
import com.garulf.overwatch.settings.SettingsKeys
import com.garulf.overwatch.steam.SteamApiKey
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PairingStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val serverPem = "-----BEGIN CERTIFICATE-----\nZmFrZQ==\n-----END CERTIFICATE-----\n"

    private val pairingData by lazy { dataStore(folder.root, "gamestream_pairing") }

    private fun store(create: () -> ClientIdentity = { sharedIdentity }) = PairingStore(pairingData, create)

    @Test
    fun identityCreatedOnceAndPersisted() = runBlocking {
        var created = 0
        val create = { created++; sharedIdentity }
        val first = store(create = create).identity()
        val second = store(create = create).identity()
        assertEquals(1, created)
        assertArrayEquals(first.certificate.encoded, second.certificate.encoded)
        assertArrayEquals(sharedIdentity.certificate.encoded, second.certificate.encoded)
        assertArrayEquals(sharedIdentity.privateKey.encoded, second.privateKey.encoded)
    }

    @Test
    fun identityIsDecodedOnceUntilThePairingChanges() = runBlocking {
        val store = store()
        val first = store.identity()
        assertSame(first, store.identity())
        store.savePairing(Pairing("11111111-2222-3333-4444-555555555555", serverPem))
        val afterPairing = store.identity()
        assertNotSame(first, afterPairing)
        assertArrayEquals(first.certificate.encoded, afterPairing.certificate.encoded)
        assertSame(afterPairing, store.identity())
    }

    @Test
    fun uniqueIdStableSixteenHex() = runBlocking {
        val id = store().uniqueId()
        assertTrue(id, Regex("[0-9A-F]{16}").matches(id))
        assertNotEquals("0123456789ABCDEF", id)
        assertEquals(id, store().uniqueId())
    }

    private class CountingDataStore(private val real: DataStore<Preferences>) : DataStore<Preferences> by real {
        val writes = AtomicInteger()

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            writes.incrementAndGet()
            return real.updateData(transform)
        }
    }

    @Test
    fun uniqueIdIsReadOnceHoweverManyRequestsAskForIt() = runBlocking {
        val counting = CountingDataStore(pairingData)
        val store = PairingStore(counting, { sharedIdentity })
        val ids = List(8) { async(Dispatchers.Default) { store.uniqueId() } }.awaitAll()
        assertEquals(ids.first(), store.uniqueId())
        assertEquals(1, ids.toSet().size)
        assertEquals(1, counting.writes.get())
    }

    @Test
    fun uniqueIdSurvivesPairingChanges() = runBlocking {
        val store = store()
        val id = store.uniqueId()
        store.savePairing(Pairing("11111111-2222-3333-4444-555555555555", serverPem))
        store.clearPairing()
        assertEquals(id, store.uniqueId())
        assertEquals(id, store().uniqueId())
    }

    @Test
    fun pairingRoundTripAndClear() = runBlocking {
        val store = store()
        assertNull(store.pairing.first())
        val pairing = Pairing("11111111-2222-3333-4444-555555555555", serverPem)
        store.savePairing(pairing)
        assertEquals(pairing, store.pairing.first())
        assertEquals(pairing, store().pairing.first())
        store.clearPairing()
        assertNull(store.pairing.first())
    }

    @Test
    fun toStringsRedact() {
        val pairing = Pairing("11111111-2222-3333-4444-555555555555", serverPem)
        assertFalse(pairing.toString().contains("BEGIN"))
        assertFalse(pairing.toString().contains("ZmFrZQ"))
        assertEquals("ClientIdentity(***)", sharedIdentity.toString())
    }

    @Test
    fun pairingKeysOutsideBackup() = runBlocking {
        val store = store()
        store.identity()
        store.uniqueId()
        store.savePairing(Pairing("11111111-2222-3333-4444-555555555555", serverPem))

        val settings = settingsStore(dataStore(folder.root, "settings"))
        val secrets = secretStore(dataStore(folder.root, "secrets"))
        secrets.setSteamApiKey(SteamApiKey("00000000000000000000000000000000"))
        val service = BackupService(
            settings, secrets, FakeAppPrefStore(), FakePlayDefaultStore(), com.garulf.overwatch.backup.RecordingEraser(),
            deviceName = { "Test TV" }, clock = { Instant.parse("2026-12-08T18:05:00Z") },
        )
        val encoded = BackupCodec.encode(service.snapshot(includeSecrets = true))
        assertFalse(encoded.contains("BEGIN"))
        assertFalse(encoded.contains("PRIVATE KEY"))

        val reserved = (SettingsKeys.all + SecretKeys.all).map { it.name }.toSet()
        assertTrue(PairingKeys.all.map { it.name }.none { it in reserved })
        assertTrue(PairingKeys.all.isNotEmpty())
    }

    private companion object {
        val sharedIdentity: ClientIdentity by lazy { newClientIdentity(System.currentTimeMillis()) }
    }
}
