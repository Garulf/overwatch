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
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.decodeCertificatePem
import java.io.IOException
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val DEVICE_NAME = "Overwatch"
private const val LIST_READ_SECONDS = 5L
private const val PIN_READ_SECONDS = 180L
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
}

class GameStreamClient(
    private val http: OkHttpClient,
    private val store: PairingStore,
    private val newUuid: () -> String = { UUID.randomUUID().toString() },
) : GameStreamApi {
    private val pinnedClients = ConcurrentHashMap<String, OkHttpClient>()

    override suspend fun serverInfo(host: GameHostConfig, pairing: Pairing?): ServerInfo =
        parseBody(clientFor(pairing), request(host, pairing, "serverinfo"), ::parseServerInfo)

    override suspend fun appList(host: GameHostConfig, pairing: Pairing): List<HostApp> =
        parseBody(clientFor(pairing, LIST_READ_SECONDS), request(host, pairing, "applist"), ::parseAppList)

    override suspend fun appAsset(host: GameHostConfig, pairing: Pairing, appId: String): ByteArray {
        val request = request(
            host, pairing, "appasset", "appid" to appId, "AssetType" to ASSET_TYPE_BOX_ART, "AssetIdx" to "0",
        )
        return execute(clientFor(pairing, LIST_READ_SECONDS), request) { it.bytes() }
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

    private suspend fun clientFor(pairing: Pairing?, readSeconds: Long? = null): OkHttpClient {
        val base = if (pairing == null) http else pinnedClient(pairing)
        return if (readSeconds == null) base else base.newBuilder().readTimeout(readSeconds, TimeUnit.SECONDS).build()
    }

    private suspend fun pinnedClient(pairing: Pairing): OkHttpClient {
        pinnedClients[pairing.serverCertPem]?.let { return it }
        val identity = store.identity()
        return withContext(Dispatchers.Default) {
            pinnedClients.getOrPut(pairing.serverCertPem) { buildPinnedClient(identity, pairing) }
        }
    }

    private fun buildPinnedClient(identity: ClientIdentity, pairing: Pairing): OkHttpClient {
        val pinned = pairing.serverCertPem.decodeCertificatePem()
        val keys = HandshakeCertificates.Builder().heldCertificate(identity.held()).build().keyManager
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
        execute(client, request) { parse(it.string()) }

    private suspend fun <T> execute(client: OkHttpClient, request: Request, read: (okhttp3.ResponseBody) -> T): T {
        val response = client.newCall(request).await()
        return withContext(Dispatchers.IO) {
            response.use {
                read(it.body)
            }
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
