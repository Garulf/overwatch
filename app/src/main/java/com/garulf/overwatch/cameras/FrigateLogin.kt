package com.garulf.overwatch.cameras

import com.garulf.overwatch.http.localNetworkOnly
import java.io.IOException
import java.net.UnknownHostException
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.X509TrustManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.ByteString.Companion.toByteString

private const val ADDRESS_ERROR = "Enter Frigate's address, such as https://192.168.1.10:8971."
private const val OPEN_PORT = "Port 5000 has no login. Use Frigate's port with a login, usually 8971."
private const val LOCAL_ONLY = "Use HTTPS for Frigate outside your local network."
private const val LOGIN_OFF = "Frigate's login is off. Turn on authentication in Frigate, then use port 8971."
private const val WRONG_LOGIN = "Frigate didn't accept the username or password."
private const val TOO_MANY_LOGINS = "Frigate is limiting logins. Wait a minute, then try again."
private const val CERTIFICATE_CHANGED = "Frigate's certificate changed. Reconnect in Settings."
private const val UNREACHABLE = "Could not reach Frigate. Check the address and network."
private const val DEFAULT_PORT = 8971
private const val OPEN_PORT_NUMBER = 5000
private const val DEFAULT_LIFETIME_SECONDS = 24L * 60 * 60
private const val EARLY_MS = 5 * 60_000L
private const val LOGIN_PAUSE_MS = 60_000L
private const val UNREACHABLE_PAUSE_MS = 5_000L

internal open class FrigateFailure(val reason: String) : IOException(reason)

internal class WrongLogin : FrigateFailure(WRONG_LOGIN)

internal class FrigateAccount(val user: String, val password: String) {
    override fun toString() = "FrigateAccount(***)"
}

internal class FrigateToken(val value: String, val lifetimeMs: Long, val admin: Boolean) {
    override fun toString() = "FrigateToken(***)"
}

internal fun frigateAddress(input: String): HttpUrl {
    val text = input.trim()
    val typed = text.takeIf { "://" in it } ?: "https://$text"
    val url = typed.toHttpUrlOrNull() ?: throw FrigateFailure(ADDRESS_ERROR)
    if (text.any { it.isWhitespace() || it == '\\' } || url.username.isNotEmpty() || url.password.isNotEmpty() ||
        url.query != null || url.fragment != null
    ) throw FrigateFailure(ADDRESS_ERROR)
    val noPortTyped = typed !== text && url.port == HttpUrl.defaultPort(url.scheme)
    val address = if (noPortTyped) url.newBuilder().port(DEFAULT_PORT).build() else url
    if (address.port == OPEN_PORT_NUMBER) throw FrigateFailure(OPEN_PORT)
    return address.newBuilder().addPathSegment("").build().let { if (address.encodedPath.endsWith("/")) address else it }
}

internal fun Certificate.fingerprint(): String =
    encoded.toByteString().sha256().hex().uppercase().chunked(2).joinToString(":")

private class FingerprintTrust(private val accepted: String?) : X509TrustManager {
    @Volatile var seen: String? = null

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        seen = chain?.firstOrNull()?.fingerprint()
        if (accepted == null || seen != accepted) throw CertificateException("Certificate is not the trusted one")
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("Client certificates are not accepted")
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

private fun OkHttpClient.Builder.trustOnly(trust: FingerprintTrust, accepted: String?): OkHttpClient.Builder {
    val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), SecureRandom()) }
    return sslSocketFactory(context.socketFactory, trust).hostnameVerifier { _, session ->
        accepted != null && runCatching { session.peerCertificates.first().fingerprint() }.getOrNull() == accepted
    }
}

internal fun frigateHttp(address: HttpUrl, fingerprint: String?): OkHttpClient = OkHttpClient.Builder()
    .followRedirects(false)
    .followSslRedirects(false)
    .connectTimeout(6, TimeUnit.SECONDS)
    .apply {
        if (!address.isHttps) localNetworkOnly(LOCAL_ONLY)
        else if (fingerprint != null) trustOnly(FingerprintTrust(fingerprint), fingerprint)
    }
    .build()

internal fun seenFingerprint(address: HttpUrl): String? {
    val trust = FingerprintTrust(null)
    val probe = OkHttpClient.Builder().followRedirects(false).callTimeout(12, TimeUnit.SECONDS).trustOnly(trust, null).build()
    try {
        probe.newCall(Request.Builder().url(address).build()).execute().close()
    } catch (_: IOException) {
        return trust.seen
    }
    return null
}

// A host with several addresses fails with the first error and carries the others as suppressed ones.
internal fun Throwable.isCertificateProblem(): Boolean =
    generateSequence(this) { it.cause }.any { it is CertificateException || it is SSLPeerUnverifiedException } ||
        suppressed.any { it.isCertificateProblem() }

internal fun frigateFailure(error: IOException): FrigateFailure = when {
    error is FrigateFailure -> error
    error is UnknownHostException && error.message == LOCAL_ONLY -> FrigateFailure(LOCAL_ONLY)
    error.isCertificateProblem() -> FrigateFailure(CERTIFICATE_CHANGED)
    else -> FrigateFailure(UNREACHABLE)
}

internal fun logIn(http: OkHttpClient, address: HttpUrl, account: FrigateAccount): FrigateToken {
    val body = buildJsonObject {
        put("user", account.user)
        put("password", account.password)
    }.toString().toRequestBody("application/json".toMediaType())
    val request = Request.Builder().url(address.resolve("api/login")!!).header("X-CSRF-TOKEN", "1").post(body).build()
    val quick = http.newBuilder().callTimeout(12, TimeUnit.SECONDS).build()
    return quick.newCall(request).execute().use { response ->
        when (response.code) {
            200 -> response.token() ?: throw FrigateFailure("Frigate sent no login token. Check the address.")
            401 -> throw WrongLogin()
            404 -> throw FrigateFailure(LOGIN_OFF)
            429 -> throw FrigateFailure(TOO_MANY_LOGINS)
            else -> throw FrigateFailure("Frigate returned HTTP ${response.code}.")
        }
    }
}

private fun Response.token(): FrigateToken? = headers("Set-Cookie").firstNotNullOfOrNull { cookie ->
    val value = cookie.substringBefore(';').substringAfter('=', "").trim('"')
    val claims = value.split('.').takeIf { it.size == 3 }?.let { parts ->
        runCatching { Json.parseToJsonElement(String(Base64.getUrlDecoder().decode(parts[1]))) }.getOrNull()
    } ?: return@firstNotNullOfOrNull null
    val expires = claims.value("exp")?.longOrNull ?: return@firstNotNullOfOrNull null
    val lifetime = claims.value("iat")?.longOrNull?.let { expires - it } ?: DEFAULT_LIFETIME_SECONDS
    FrigateToken(value, lifetime * 1000, claims.value("role")?.contentOrNull == "admin")
}

internal interface FrigateTokens {
    fun current(): String
    fun renew(rejected: String): String?
}

internal class LoginTokens(
    first: FrigateToken?,
    private val clock: () -> Long,
    private val login: () -> FrigateToken,
) : FrigateTokens {
    private class Held(val token: FrigateToken, now: Long) {
        val renewAt = now + token.lifetimeMs - minOf(EARLY_MS, token.lifetimeMs / 10)
        val endsAt = now + token.lifetimeMs
    }

    @Volatile private var held = first?.let { Held(it, clock()) }
    private var pausedUntil = Long.MIN_VALUE
    private var failure: FrigateFailure? = null

    fun ready(): String? = held?.takeIf { clock() < it.endsAt }?.token?.value

    fun wantsLogin(): Boolean = held?.let { clock() >= it.renewAt } ?: true

    @Synchronized override fun current(): String {
        val now = clock()
        held?.takeIf { now < it.renewAt }?.let { return it.token.value }
        return logInAgain(pause = false) ?: ready() ?: throw (failure ?: FrigateFailure(UNREACHABLE))
    }

    @Synchronized override fun renew(rejected: String): String? {
        val token = held?.token?.value
        if (token != null && token != rejected) return token
        return logInAgain(pause = true)
    }

    private fun logInAgain(pause: Boolean): String? {
        val now = clock()
        if (failure is WrongLogin || now < pausedUntil) return null
        if (pause) pausedUntil = now + LOGIN_PAUSE_MS
        return try {
            val token = login()
            held = Held(token, now)
            failure = null
            token.value
        } catch (e: IOException) {
            pausedUntil = now + if (e is FrigateFailure) LOGIN_PAUSE_MS else UNREACHABLE_PAUSE_MS
            failure = frigateFailure(e)
            if (failure is WrongLogin) held = null
            null
        }
    }
}
