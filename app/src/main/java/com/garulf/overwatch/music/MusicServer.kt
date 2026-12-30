package com.garulf.overwatch.music

import com.garulf.overwatch.http.await
import com.garulf.overwatch.http.localNetworkOnly
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

private const val ADDRESS_ERROR = "Enter Music Assistant's address, such as http://192.168.1.10:8095."
private const val LOCAL_ONLY = "Use HTTPS for Music Assistant outside your local network."
private const val WRONG_LOGIN = "Music Assistant didn't accept the username or password."
private const val WRONG_TOKEN = "Music Assistant didn't accept the token."
private const val NOT_SET_UP = "Finish setting up Music Assistant in a browser first."
private const val NO_LOGIN = "This address has no Music Assistant login. Check it, and that the server is 2.7 or newer."
private const val NOT_LET_IN = "Music Assistant didn't accept this TV's login. Reconnect in Settings."
private const val NOT_ALLOWED = "This Music Assistant account isn't allowed to do that."
private const val UNREACHABLE = "Could not reach Music Assistant. Check the address and network."
private const val BAD_ANSWER = "Music Assistant sent an answer this app can't read."
private const val TOO_MUCH = "Music Assistant sent too much data."
private const val DEVICE_NAME = "Overwatch"
private const val DEFAULT_PORT = 8095
private const val MAX_BYTES = 16L * 1024 * 1024
private const val MAX_REASON = 200
private val JSON_TYPE = "application/json".toMediaType()

internal class MusicFailure(val reason: String) : IOException(reason)

internal fun musicAddress(input: String): HttpUrl {
    val text = input.trim()
    val typed = text.takeIf { "://" in it } ?: "http://$text"
    val url = typed.toHttpUrlOrNull() ?: throw MusicFailure(ADDRESS_ERROR)
    if (text.any { it.isWhitespace() || it == '\\' } || url.username.isNotEmpty() || url.password.isNotEmpty() ||
        url.query != null || url.fragment != null
    ) throw MusicFailure(ADDRESS_ERROR)
    val noPortTyped = typed !== text && url.port == HttpUrl.defaultPort(url.scheme)
    val address = if (noPortTyped) url.newBuilder().port(DEFAULT_PORT).build() else url
    return if (address.encodedPath.endsWith("/")) address else address.newBuilder().addPathSegment("").build()
}

private fun httpFor(address: HttpUrl) = OkHttpClient.Builder()
    .followRedirects(false)
    .followSslRedirects(false)
    .connectTimeout(6, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .callTimeout(30, TimeUnit.SECONDS)
    .apply { if (!address.isHttps) localNetworkOnly(LOCAL_ONLY) }
    .build()

/** Music Assistant's HTTP API, as the person [token] belongs to. */
internal class MusicServer(val address: HttpUrl, private val token: String, private val http: OkHttpClient = httpFor(address)) {
    suspend fun command(name: String, args: JsonObjectBuilder.() -> Unit = {}): JsonElement {
        val body = buildJsonObject {
            put("message_id", "1")
            put("command", name)
            putJsonObject("args", args)
        }
        return http.post(address.resolve("api")!!, body, token) { response ->
            when (response.code) {
                in 200..299 -> response.json()
                401 -> throw MusicFailure(NOT_LET_IN)
                403 -> throw MusicFailure(NOT_ALLOWED)
                else -> throw MusicFailure(response.reason())
            }
        }
    }

    suspend fun logOut() {
        http.post(address.resolve("auth/logout")!!, JsonObject(emptyMap()), token) {}
    }
}

/** Trades the login for a token of its own, so the password never has to be kept. A blank [user] means [secret] is a token already. */
internal suspend fun musicToken(address: HttpUrl, user: String, secret: String): String {
    if (user.isBlank()) return secret.trim().takeIf { it.isNotEmpty() && it.all { c -> c in '!'..'~' } } ?: throw MusicFailure(WRONG_TOKEN)
    val session = logIn(address, user, secret)
    val server = MusicServer(address, session)
    val lasting = try {
        server.command("auth/token/create") { put("name", DEVICE_NAME) }.text()
    } catch (_: MusicFailure) {
        null
    } ?: return session
    try {
        server.logOut()
    } catch (_: MusicFailure) {
        // The short login ends by itself after a while.
    }
    return lasting
}

private suspend fun logIn(address: HttpUrl, user: String, password: String): String {
    val login = buildJsonObject {
        putJsonObject("credentials") {
            put("username", user)
            put("password", password)
        }
        put("device_name", DEVICE_NAME)
    }
    return httpFor(address).post(address.resolve("auth/login")!!, login, token = null) { response ->
        when (response.code) {
            in 200..299 -> response.json().field("token").text() ?: throw MusicFailure(BAD_ANSWER)
            401 -> throw MusicFailure(WRONG_LOGIN)
            403, 503 -> throw MusicFailure(NOT_SET_UP)
            404, 405 -> throw MusicFailure(NO_LOGIN)
            else -> throw MusicFailure(response.reason())
        }
    }
}

private suspend fun <T> OkHttpClient.post(url: HttpUrl, body: JsonObject, token: String?, read: (Response) -> T): T = try {
    val request = Request.Builder().url(url).post(body.toString().toRequestBody(JSON_TYPE))
        .apply { if (token != null) header("Authorization", "Bearer $token") }
        .build()
    val response = newCall(request).await()
    withContext(Dispatchers.IO) { response.use(read) }
} catch (e: IOException) {
    throw musicFailure(e)
}

private fun musicFailure(error: IOException): MusicFailure = when {
    error is MusicFailure -> error
    error is UnknownHostException && error.message == LOCAL_ONLY -> MusicFailure(LOCAL_ONLY)
    else -> MusicFailure(UNREACHABLE)
}

private fun Response.json(): JsonElement {
    val source = body.source()
    if (source.request(MAX_BYTES + 1)) throw MusicFailure(TOO_MUCH)
    val text = source.readUtf8()
    if (text.isBlank()) return JsonNull
    return try {
        Json.parseToJsonElement(text)
    } catch (_: SerializationException) {
        throw MusicFailure(BAD_ANSWER)
    }
}

private fun Response.reason(): String {
    val details = try {
        json().field("details").text()
    } catch (_: MusicFailure) {
        null
    }
    return details?.takeIf { it.isNotBlank() }?.take(MAX_REASON) ?: "Music Assistant returned HTTP $code."
}
