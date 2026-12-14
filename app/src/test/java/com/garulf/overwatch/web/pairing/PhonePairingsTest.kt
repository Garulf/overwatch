package com.garulf.overwatch.web.pairing

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import com.garulf.overwatch.backup.BackupService
import com.garulf.overwatch.backup.FakeAppPrefStore
import com.garulf.overwatch.backup.FakePlayDefaultStore
import com.garulf.overwatch.backup.RecordingEraser
import com.garulf.overwatch.backup.dataStore as backupDataStore
import com.garulf.overwatch.backup.secretStore
import com.garulf.overwatch.backup.settingsStore
import java.io.File
import java.security.SecureRandom
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PhonePairingsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var now = 1_000_000L
    private val file by lazy { File(folder.root, "phone_access.preferences_pb") }
    private val pairings by lazy {
        PhonePairings(
            PreferenceDataStoreFactory.create(scope = scope, produceFile = { file }),
            SecureRandom(),
            { now },
        )
    }

    @After
    fun tearDown() = scope.cancel()

    private fun paired(ua: String? = "Mozilla/5.0 (Linux; Android 14)"): RedeemResult.Paired {
        val offer = pairings.offer()
        return runBlocking { pairings.redeem(offer.code, ua) } as RedeemResult.Paired
    }

    private fun wrongCode(code: String) = if (code == "000000") "000001" else "000000"

    @Test
    fun redeemRightCodePairs() {
        val offer = pairings.offer()
        assertEquals(6, offer.code.length)
        assertTrue(offer.code.all { it.isDigit() })
        assertEquals(now + 300_000, offer.expiresAt)

        val result = runBlocking { pairings.redeem(offer.code, "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0)") }

        result as RedeemResult.Paired
        assertEquals("iPhone", result.phone.name)
        assertEquals(8, result.phone.id.length)
        assertEquals(now, result.phone.pairedAt)
        assertEquals(result.phone, runBlocking { pairings.verify(result.deviceToken) })
        assertEquals(listOf(result.phone), runBlocking { pairings.phones.first() })
        assertNull(pairings.currentOffer.value)
    }

    @Test
    fun codeIsOneUse() {
        val offer = pairings.offer()
        assertTrue(runBlocking { pairings.redeem(offer.code, null) } is RedeemResult.Paired)
        assertEquals(RedeemResult.Expired, runBlocking { pairings.redeem(offer.code, null) })
    }

    @Test
    fun codeExpiresAfterFiveMinutes() {
        val offer = pairings.offer()
        now += 300_001
        assertEquals(RedeemResult.Expired, runBlocking { pairings.redeem(offer.code, null) })
    }

    @Test
    fun redeemWithoutOfferIsExpired() {
        assertEquals(RedeemResult.Expired, runBlocking { pairings.redeem("123456", null) })
    }

    @Test
    fun fiveWrongTriesLockTheOffer() {
        val offer = pairings.offer()
        repeat(5) { assertEquals(RedeemResult.Wrong, runBlocking { pairings.redeem(wrongCode(offer.code), null) }) }
        assertEquals(RedeemResult.Locked, runBlocking { pairings.redeem(offer.code, null) })
        assertTrue(runBlocking { pairings.phones.first() }.isEmpty())
    }

    @Test
    fun newOfferResetsTries() {
        val first = pairings.offer()
        repeat(5) { runBlocking { pairings.redeem(wrongCode(first.code), null) } }
        val second = pairings.offer()
        assertTrue(runBlocking { pairings.redeem(second.code, null) } is RedeemResult.Paired)
    }

    @Test
    fun clearOfferEndsIt() {
        val offer = pairings.offer()
        pairings.clearOffer()
        assertNull(pairings.currentOffer.value)
        assertEquals(RedeemResult.Expired, runBlocking { pairings.redeem(offer.code, null) })
    }

    @Test
    fun offerIsPublishedAndReplaced() {
        val first = pairings.offer()
        assertEquals(first, pairings.currentOffer.value)
        val second = pairings.offer()
        assertEquals(second, pairings.currentOffer.value)
    }

    @Test
    fun storesOnlyTheHash() {
        val token = paired().deviceToken
        runBlocking { pairings.phones.first() }
        assertTrue(file.exists())
        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains(token))
    }

    @Test
    fun verifyAcceptsTokenAndRejectsOthers() {
        val token = paired().deviceToken
        assertNotNull(runBlocking { pairings.verify(token) })
        assertNull(runBlocking { pairings.verify(token + "x") })
        assertNull(runBlocking { pairings.verify("") })
        assertNull(runBlocking { pairings.verify("not-a-token") })
    }

    @Test
    fun forgetRemovesOne() {
        val a = paired()
        val b = paired()
        runBlocking { pairings.forget(a.phone.id) }
        assertNull(runBlocking { pairings.verify(a.deviceToken) })
        assertNotNull(runBlocking { pairings.verify(b.deviceToken) })
        assertEquals(listOf(b.phone.id), runBlocking { pairings.phones.first() }.map { it.id })
    }

    @Test
    fun forgetAllRemovesEvery() {
        val a = paired()
        val b = paired()
        runBlocking { pairings.forgetAll() }
        assertNull(runBlocking { pairings.verify(a.deviceToken) })
        assertNull(runBlocking { pairings.verify(b.deviceToken) })
        assertTrue(runBlocking { pairings.phones.first() }.isEmpty())
    }

    @Test
    fun lastSeenBumpsAtMostOncePerMinute() {
        val token = paired().deviceToken
        val pairedAt = now

        now += 30_000
        assertEquals(pairedAt, runBlocking { pairings.verify(token) }!!.lastSeen)
        assertEquals(pairedAt, runBlocking { pairings.phones.first() }.single().lastSeen)

        now += 30_000
        runBlocking { pairings.verify(token) }
        assertEquals(now, runBlocking { pairings.phones.first() }.single().lastSeen)

        val bumped = now
        now += 59_999
        runBlocking { pairings.verify(token) }
        assertEquals(bumped, runBlocking { pairings.phones.first() }.single().lastSeen)
    }

    @Test
    fun phoneNameFromUserAgent() {
        assertEquals("iPhone", paired("Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X)").phone.name)
        assertEquals("iPad", paired("Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X)").phone.name)
        assertEquals("Android phone", paired("Mozilla/5.0 (Linux; Android 14; Pixel 8)").phone.name)
        assertEquals("Browser", paired("Mozilla/5.0 (X11; Linux x86_64)").phone.name)
        assertEquals("Browser", paired(null).phone.name)
    }

    @Test
    fun enabledDefaultsToTrueAndPersists() {
        assertTrue(runBlocking { pairings.enabled.first() })
        runBlocking { pairings.setEnabled(false) }
        assertFalse(runBlocking { pairings.enabled.first() })
        runBlocking { pairings.setEnabled(true) }
        assertTrue(runBlocking { pairings.enabled.first() })
    }

    @Test
    fun pairingsSurviveANewInstanceOverTheSameFile() {
        val token = paired().deviceToken
        scope.cancel()
        val reopenScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val reopened = PhonePairings(
                PreferenceDataStoreFactory.create(scope = reopenScope, produceFile = { file }),
                SecureRandom(),
                { now },
            )
            assertNotNull(runBlocking { reopened.verify(token) })
        } finally {
            reopenScope.cancel()
        }
    }

    @Test
    fun backupHasNoPhoneKeys() {
        paired()
        val settings = settingsStore(backupDataStore(folder.root, "s"))
        val secrets = secretStore(backupDataStore(folder.root, "k"))
        val service = BackupService(
            settings, secrets, FakeAppPrefStore(), FakePlayDefaultStore(), RecordingEraser(), { "tv" }, { Instant.parse("2026-12-08T18:05:00Z") },
        )

        val text = com.garulf.overwatch.backup.BackupCodec.encode(runBlocking { service.snapshot(includeSecrets = true) })

        assertFalse(text.contains("phone", ignoreCase = true))
    }

    private val phonesKey = androidx.datastore.preferences.core.stringPreferencesKey("paired_phones")

    private fun seedStore(raw: String) = runBlocking {
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        store.edit { it[phonesKey] = raw }
        store
    }

    @Test
    fun lastSeenBumpDoesNotReemitEnabled() = runBlocking {
        val first = paired()
        val emissions = mutableListOf<Boolean>()
        val job = scope.launch { pairings.enabled.collect { emissions += it } }
        while (emissions.isEmpty()) delay(10)
        now += 120_000
        pairings.verify(first.deviceToken)
        delay(300)
        job.cancel()
        assertEquals(listOf(true), emissions)
    }

    @Test
    fun unknownFieldsAreIgnored() = runBlocking {
        val store = seedStore("""[{"id":"abcd1234","hash":"h","name":"Pixel","pairedAt":1,"lastSeen":2,"extra":true}]""")
        val reread = PhonePairings(store, SecureRandom(), { now })
        assertEquals(listOf("abcd1234"), reread.phones.first().map { it.id })
    }

    @Test
    fun corruptListIsNotOverwritten() = runBlocking {
        val store = seedStore("not json")
        val reread = PhonePairings(store, SecureRandom(), { now })
        assertTrue(reread.phones.first().isEmpty())
        val offer = reread.offer()
        try {
            reread.redeem(offer.code, null)
            org.junit.Assert.fail("redeem should fail on a corrupt list")
        } catch (_: Exception) {
        }
        try {
            reread.forget("x")
            org.junit.Assert.fail("forget should fail on a corrupt list")
        } catch (_: Exception) {
        }
        assertEquals("not json", store.data.first()[phonesKey])
    }
}
