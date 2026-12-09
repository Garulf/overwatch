package com.garulf.overwatch.plex

import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

fun interface ServerProbe {
    suspend fun identity(baseUri: String): String?
}

class ConnectionProber(
    private val probe: ServerProbe,
    private val timeoutMs: Long = 3_000,
) {
    suspend fun firstReachable(candidates: List<String>, machineId: String): String? = coroutineScope {
        val answers = candidates.map { uri -> async { attempt(uri) } }
        try {
            candidates.indices.firstOrNull { answers[it].await() == machineId }?.let { candidates[it] }
        } finally {
            answers.forEach { it.cancel() }
        }
    }

    private suspend fun attempt(uri: String): String? = try {
        withTimeoutOrNull(timeoutMs) { probe.identity(uri) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

class HttpServerProbe(
    private val http: OkHttpClient,
    private val headers: suspend () -> PlexHeaders,
) : ServerProbe {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun identity(baseUri: String): String? {
        val request = headers().applyTo(Request.Builder().url("${baseUri.trimEnd('/')}/identity")).build()
        return withContext(Dispatchers.IO) {
            http.newCall(request).await().use { response ->
                if (!response.isSuccessful) return@use null
                json.parseToJsonElement(response.body.string())
                    .jsonObject["MediaContainer"]?.jsonObject
                    ?.get("machineIdentifier")?.jsonPrimitive?.content
            }
        }
    }
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
        override fun onResponse(call: Call, response: Response) = cont.resume(response) { _, _, _ -> response.close() }
    })
}
