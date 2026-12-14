package com.garulf.overwatch.web.pairing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

data class PairingOffer(val code: String, val expiresAt: Long)

data class PairedPhone(val id: String, val name: String, val pairedAt: Long, val lastSeen: Long)

sealed interface RedeemResult {
    data class Paired(val deviceToken: String, val phone: PairedPhone) : RedeemResult
    data object Wrong : RedeemResult
    data object Locked : RedeemResult
    data object Expired : RedeemResult
}

class PhonePairings(
    private val dataStore: DataStore<Preferences>,
    private val random: SecureRandom,
    private val clock: () -> Long,
) {
    private val offerLock = Any()
    private var active: ActiveOffer? = null
    private val offerFlow = MutableStateFlow<PairingOffer?>(null)

    val currentOffer: StateFlow<PairingOffer?> = offerFlow

    val phones: Flow<List<PairedPhone>> = dataStore.data.map { prefs -> decode(prefs).map { it.toPhone() } }.distinctUntilChanged()

    val enabled: Flow<Boolean> = dataStore.data.map { it[ENABLED] ?: true }.distinctUntilChanged()

    fun offer(): PairingOffer = synchronized(offerLock) {
        val offer = PairingOffer(newCode(), clock() + OFFER_LIFETIME_MS)
        active = ActiveOffer(offer)
        offerFlow.value = offer
        offer
    }

    fun clearOffer() = synchronized(offerLock) {
        active = null
        offerFlow.value = null
    }

    suspend fun redeem(code: String, userAgent: String?): RedeemResult {
        val failure = synchronized(offerLock) { judge(code) }
        if (failure != null) return failure
        val token = newToken()
        val hash = sha256Hex(token)
        val now = clock()
        val stored = StoredPhone(hash.take(ID_LENGTH), hash, phoneName(userAgent), now, now)
        dataStore.edit { it[PHONES] = encode(decodeForWrite(it) + stored) }
        return RedeemResult.Paired(token, stored.toPhone())
    }

    suspend fun verify(deviceToken: String): PairedPhone? {
        val hash = sha256Hex(deviceToken)
        val found = decode(dataStore.data.first()).firstOrNull { matches(it.hash, hash) } ?: return null
        val now = clock()
        if (now - found.lastSeen < LAST_SEEN_INTERVAL_MS) return found.toPhone()
        dataStore.edit { prefs ->
            prefs[PHONES] = encode(decodeForWrite(prefs).map { if (it.id == found.id) it.copy(lastSeen = now) else it })
        }
        return found.copy(lastSeen = now).toPhone()
    }

    suspend fun forget(id: String) {
        dataStore.edit { prefs -> prefs[PHONES] = encode(decodeForWrite(prefs).filterNot { it.id == id }) }
    }

    suspend fun forgetAll() {
        dataStore.edit { it.remove(PHONES) }
    }

    suspend fun setEnabled(on: Boolean) {
        dataStore.edit { it[ENABLED] = on }
    }

    private fun judge(code: String): RedeemResult? {
        val current = active ?: return RedeemResult.Expired
        if (clock() > current.offer.expiresAt) {
            clearOfferLocked()
            return RedeemResult.Expired
        }
        if (current.wrongTries >= MAX_WRONG_TRIES) return RedeemResult.Locked
        if (!matches(current.offer.code, code)) {
            current.wrongTries++
            if (current.wrongTries >= MAX_WRONG_TRIES) offerFlow.value = null
            return RedeemResult.Wrong
        }
        clearOfferLocked()
        return null
    }

    private fun clearOfferLocked() {
        active = null
        offerFlow.value = null
    }

    private fun newCode(): String = random.nextInt(CODE_SPACE).toString().padStart(CODE_LENGTH, '0')

    private fun newToken(): String {
        val bytes = ByteArray(TOKEN_BYTES).also(random::nextBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private class ActiveOffer(val offer: PairingOffer, var wrongTries: Int = 0)

    @Serializable
    private data class StoredPhone(val id: String, val hash: String, val name: String, val pairedAt: Long, val lastSeen: Long) {
        fun toPhone() = PairedPhone(id, name, pairedAt, lastSeen)
    }

    private companion object {
        val PHONES = stringPreferencesKey("paired_phones")
        val ENABLED = booleanPreferencesKey("enabled")
        val LIST = ListSerializer(StoredPhone.serializer())

        const val OFFER_LIFETIME_MS = 300_000L
        const val LAST_SEEN_INTERVAL_MS = 60_000L
        const val MAX_WRONG_TRIES = 5
        const val CODE_LENGTH = 6
        const val CODE_SPACE = 1_000_000
        const val TOKEN_BYTES = 32
        const val ID_LENGTH = 8

        val JSON = Json { ignoreUnknownKeys = true }

        fun decode(prefs: Preferences): List<StoredPhone> =
            prefs[PHONES]?.let { runCatching { JSON.decodeFromString(LIST, it) }.getOrNull() } ?: emptyList()

        fun decodeForWrite(prefs: Preferences): List<StoredPhone> =
            prefs[PHONES]?.let { JSON.decodeFromString(LIST, it) } ?: emptyList()

        fun encode(phones: List<StoredPhone>): String = JSON.encodeToString(LIST, phones)

        fun matches(expected: String, actual: String): Boolean =
            MessageDigest.isEqual(expected.toByteArray(), actual.toByteArray())

        fun sha256Hex(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

        fun phoneName(userAgent: String?): String = when {
            userAgent == null -> "Browser"
            "iPhone" in userAgent -> "iPhone"
            "iPad" in userAgent -> "iPad"
            "Android" in userAgent -> "Android phone"
            else -> "Browser"
        }
    }
}
