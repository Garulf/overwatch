package com.garulf.overwatch.gamestream

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.tls.HeldCertificate
import okhttp3.tls.decodeCertificatePem
import java.io.IOException
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.net.Socket
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509KeyManager
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val DEVICE_NAME = "Overwatch"
private const val LIST_READ_SECONDS = 5L
private const val PIN_READ_SECONDS = 180L
private const val CANCEL_READ_SECONDS = 15L
private const val LAUNCH_READ_SECONDS = 120L
private const val RESUME_READ_SECONDS = 15L
private const val ASSET_TYPE_BOX_ART = "2"

interface GameStreamApi {
    suspend fun serverInfo(host: GameHostConfig, pairing: Pairing? = null): ServerInfo

    suspend fun appList(host: GameHostConfig, pairing: Pairing): List<HostApp>

    suspend fun appAsset(host: GameHostConfig, pairing: Pairing, appId: String): ByteArray

    suspend fun pair(
        host: GameHostConfig,
        params: List<Pair<String, String>>,
        httpsWith: Pairing? = null,
        waitForPin: Boolean = false,
    ): PairResponse

    /** Ends the host's running app, as Moonlight's "Quit session" does. False when the host says it did not. */
    suspend fun cancel(host: GameHostConfig, pairing: Pairing): Boolean

    /** Starts (`launch`) or rejoins (`resume`) an app for a stream. */
    suspend fun launch(
        host: GameHostConfig,
        pairing: Pairing,
        verb: String,
        query: List<Pair<String, String>>,
    ): LaunchAnswer = throw UnsupportedOperationException("launch")
}

class GameStreamClient(
    httpClient: () -> OkHttpClient,
    private val store: PairingStore,
    private val newUuid: () -> String = { UUID.randomUUID().toString() },
    private val resumeReadSeconds: Long = RESUME_READ_SECONDS,
) : GameStreamApi {
    private val lazyHttp = lazy(httpClient)
    @Volatile
    private var pinned: PinnedClient? = null

    override suspend fun serverInfo(host: GameHostConfig, pairing: Pairing?): ServerInfo =
        parseBody(clientFor(pairing), request(host, pairing, "serverinfo"), ::parseServerInfo)

    override suspend fun appList(host: GameHostConfig, pairing: Pairing): List<HostApp> =
        parseBody(clientFor(pairing, LIST_READ_SECONDS), request(host, pairing, "applist"), ::parseAppList)

    override suspend fun appAsset(host: GameHostConfig, pairing: Pairing, appId: String): ByteArray {
        val request = request(
            host, pairing, "appasset", "appid" to appId, "AssetType" to ASSET_TYPE_BOX_ART, "AssetIdx" to "0",
        )
        return execute(clientFor(pairing, LIST_READ_SECONDS), request) { response ->
            if (!response.isSuccessful) throw IOException("appasset answered HTTP ${response.code}")
            response.body.bytes().also { if (!it.isImage()) throw IOException("appasset body is not an image") }
        }
    }

    override suspend fun pair(
        host: GameHostConfig,
        params: List<Pair<String, String>>,
        httpsWith: Pairing?,
        waitForPin: Boolean,
    ): PairResponse {
        val readSeconds = if (waitForPin) PIN_READ_SECONDS else null
        val request = request(
            host, httpsWith, "pair", *(listOf("devicename" to DEVICE_NAME, "updateState" to "1") + params).toTypedArray(),
        )
        return parseBody(clientFor(httpsWith, readSeconds), request, ::parsePair)
    }

    override suspend fun cancel(host: GameHostConfig, pairing: Pairing): Boolean =
        parseBody(clientFor(pairing, CANCEL_READ_SECONDS), request(host, pairing, "cancel"), ::parseCancel)

    override suspend fun launch(
        host: GameHostConfig,
        pairing: Pairing,
        verb: String,
        query: List<Pair<String, String>>,
    ): LaunchAnswer {
        val request = request(host, pairing, verb, *query.toTypedArray())
        val readSeconds = if (verb == "resume") resumeReadSeconds else LAUNCH_READ_SECONDS
        return parseBody(clientFor(pairing, readSeconds), request) { parseLaunch(it, verb) }
    }

    private suspend fun request(
        host: GameHostConfig,
        pairing: Pairing?,
        path: String,
        vararg extra: Pair<String, String>,
    ): Request {
        val secure = pairing != null
        val url = HttpUrl.Builder()
            .scheme(if (secure) "https" else "http")
            .host(host.address)
            .port(if (secure) host.httpsPort else host.httpPort)
            .addPathSegment(path)
            .addQueryParameter("uniqueid", store.uniqueId())
            .addQueryParameter("uuid", newUuid())
            .apply { extra.forEach { (name, value) -> addQueryParameter(name, value) } }
            .build()
        return Request.Builder().url(url).build()
    }

    private suspend fun http(): OkHttpClient =
        if (lazyHttp.isInitialized()) lazyHttp.value else withContext(Dispatchers.IO) { lazyHttp.value }

    private suspend fun clientFor(pairing: Pairing?, readSeconds: Long? = null): OkHttpClient {
        val base = if (pairing == null) http() else pinnedClient(pairing)
        return if (readSeconds == null) base else base.newBuilder().readTimeout(readSeconds, TimeUnit.SECONDS).build()
    }

    private class PinnedClient(val identity: ClientIdentity, val serverCertPem: String, val client: OkHttpClient)

    private suspend fun pinnedClient(pairing: Pairing): OkHttpClient {
        val identity = store.identity()
        pinned?.takeIf { it.identity === identity && it.serverCertPem == pairing.serverCertPem }?.let { return it.client }
        val base = http()
        val client = withContext(Dispatchers.Default) { buildPinnedClient(base, identity, pairing) }
        pinned = PinnedClient(identity, pairing.serverCertPem, client)
        return client
    }

    private fun buildPinnedClient(http: OkHttpClient, identity: ClientIdentity, pairing: Pairing): OkHttpClient {
        val pinned = pairing.serverCertPem.decodeCertificatePem()
        val keys = fixedAliasKeyManager(identity.held())
        val trust = PinnedCertTrustManager(pinned)
        val context = SSLContext.getInstance("TLS").apply { init(arrayOf(keys), arrayOf(trust), SecureRandom()) }
        return http.newBuilder()
            .sslSocketFactory(context.socketFactory, trust)
            .hostnameVerifier { _, session ->
                runCatching { session.peerCertificates.firstOrNull()?.encoded contentEquals pinned.encoded }.getOrDefault(false)
            }
            .build()
    }

    private suspend fun <T> parseBody(client: OkHttpClient, request: Request, parse: (String) -> T): T =
        execute(client, request) { parse(it.body.string()) }

    private suspend fun <T> execute(client: OkHttpClient, request: Request, read: (Response) -> T): T {
        val response = client.newCall(request).await()
        return withContext(Dispatchers.IO) {
            response.use { read(it) }
        }
    }
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            continuation.resume(response) { _, value, _ -> value.close() }
        }
    })
}

private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
private val JPEG_SIGNATURE = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte())

private fun ByteArray.isImage() = startsWith(PNG_SIGNATURE) || startsWith(JPEG_SIGNATURE)

private fun ByteArray.startsWith(prefix: ByteArray) = size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

private const val IDENTITY_ALIAS = "overwatch"

fun fixedAliasKeyManager(identity: HeldCertificate): X509KeyManager = object : X509KeyManager {
    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(IDENTITY_ALIAS)

    override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = IDENTITY_ALIAS

    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null

    override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null

    override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(identity.certificate)

    override fun getPrivateKey(alias: String?): PrivateKey = identity.keyPair.private
}
