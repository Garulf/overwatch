package com.garulf.overwatch.gamestream

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.SecureRandom

object PairingKeys {
    val CLIENT_CERT_PEM = stringPreferencesKey("gs_client_cert_pem")
    val CLIENT_KEY_PEM = stringPreferencesKey("gs_client_key_pem")
    val UNIQUE_ID = stringPreferencesKey("gs_unique_id")
    val HOST_UNIQUE_ID = stringPreferencesKey("gs_host_unique_id")
    val SERVER_CERT_PEM = stringPreferencesKey("gs_server_cert_pem")

    val SAVED_HOSTS = stringPreferencesKey("gs_saved_hosts")
    val all: List<Preferences.Key<*>> = listOf(SAVED_HOSTS, CLIENT_CERT_PEM, CLIENT_KEY_PEM, UNIQUE_ID, HOST_UNIQUE_ID, SERVER_CERT_PEM)
}

@Serializable
internal class SavedHost(val config: GameHostConfig, val certificate: String)

private fun Preferences.savedHosts() = this[PairingKeys.SAVED_HOSTS]?.let {
    Json.decodeFromString<List<SavedHost>>(it)
}.orEmpty()

data class Pairing(val hostUniqueId: String, val serverCertPem: String) {
    override fun toString() = "Pairing(hostUniqueId=$hostUniqueId, serverCertPem=***)"
}

private const val SHARED_MOONLIGHT_ID = "0123456789ABCDEF"
private const val UNIQUE_ID_BYTES = 8

class PairingStore(
    private val dataStore: DataStore<Preferences>,
    private val create: () -> ClientIdentity,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
) {
    private val identityLock = Mutex()

    @Volatile
    private var cachedIdentity: ClientIdentity? = null
    private val uniqueIdLock = Mutex()

    @Volatile
    private var cachedUniqueId: String? = null
    private val random = SecureRandom()

    val pairing: Flow<Pairing?> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs ->
            val host = prefs[PairingKeys.HOST_UNIQUE_ID]
            val cert = prefs[PairingKeys.SERVER_CERT_PEM]
            if (host != null && cert != null) Pairing(host, cert) else null
        }

    val savedHosts: Flow<List<GameHostConfig>> = dataStore.data.map { prefs ->
        prefs.savedHosts().map { it.config }
    }

    internal suspend fun park(config: GameHostConfig?) {
        dataStore.edit { prefs ->
            val host = prefs.remove(PairingKeys.HOST_UNIQUE_ID)
            val cert = prefs.remove(PairingKeys.SERVER_CERT_PEM)
            if (config != null && host != null && cert != null && (config.uniqueId == null || config.uniqueId == host)) {
                val others = prefs.savedHosts().filterNot { it.config.uniqueId == host || it.config.address == config.address }
                prefs[PairingKeys.SAVED_HOSTS] = Json.encodeToString(others + SavedHost(config.copy(uniqueId = host), cert))
            }
        }
    }

    internal suspend fun saved(address: String) = dataStore.data.first().savedHosts().find { it.config.address == address }

    suspend fun identity(): ClientIdentity = cachedIdentity ?: identityLock.withLock {
        cachedIdentity?.let { return it }
        stored()?.let {
            cachedIdentity = it
            return it
        }
        val fresh = withContext(worker) { create() }
        dataStore.edit { prefs ->
            prefs.remove(PairingKeys.SAVED_HOSTS)
            prefs[PairingKeys.CLIENT_CERT_PEM] = fresh.certificatePem()
            prefs[PairingKeys.CLIENT_KEY_PEM] = fresh.privateKeyPem()
            prefs.remove(PairingKeys.HOST_UNIQUE_ID)
            prefs.remove(PairingKeys.SERVER_CERT_PEM)
        }
        cachedIdentity = fresh
        fresh
    }

    private suspend fun stored(): ClientIdentity? {
        val prefs = dataStore.data.first()
        val cert = prefs[PairingKeys.CLIENT_CERT_PEM] ?: return null
        val key = prefs[PairingKeys.CLIENT_KEY_PEM] ?: return null
        return try {
            ClientIdentity.fromPem(cert, key)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    suspend fun uniqueId(): String = cachedUniqueId ?: uniqueIdLock.withLock {
        cachedUniqueId ?: storedUniqueId().also { cachedUniqueId = it }
    }

    private suspend fun storedUniqueId(): String {
        var id = ""
        dataStore.edit { prefs ->
            id = prefs[PairingKeys.UNIQUE_ID] ?: newUniqueId().also { prefs[PairingKeys.UNIQUE_ID] = it }
        }
        return id
    }

    private fun newUniqueId(): String {
        while (true) {
            val bytes = ByteArray(UNIQUE_ID_BYTES).also(random::nextBytes)
            val id = bytes.joinToString("") { "%02X".format(it) }
            if (id != SHARED_MOONLIGHT_ID) return id
        }
    }

    suspend fun savePairing(p: Pairing) {
        cachedIdentity = null
        dataStore.edit { prefs ->
            prefs[PairingKeys.SAVED_HOSTS] = Json.encodeToString(prefs.savedHosts().filterNot { it.config.uniqueId == p.hostUniqueId })
            prefs[PairingKeys.HOST_UNIQUE_ID] = p.hostUniqueId
            prefs[PairingKeys.SERVER_CERT_PEM] = p.serverCertPem
        }
    }

    suspend fun clearPairing() {
        cachedIdentity = null
        dataStore.edit { prefs ->
            prefs.remove(PairingKeys.HOST_UNIQUE_ID)
            prefs.remove(PairingKeys.SERVER_CERT_PEM)
        }
    }
}
