package com.garulf.overwatch.web

import com.garulf.overwatch.http.LocalHttpServer
import com.garulf.overwatch.http.LocalHttpServer.Request
import com.garulf.overwatch.web.pairing.PairedPhone
import java.net.InetAddress

private const val COOKIE_NAME = "ow_phone"
private const val WRITE_HEADER = "x-overwatch"
private val READ_METHODS = setOf("GET", "HEAD")
private val PUBLIC_PATHS = setOf("/", "/pair", "/app.js", "/app.css", "/api/pair")
private val PORT_SUFFIX = Regex("""(:\d{1,5})?""")
private val IPV4_HOST = Regex("""\d{1,3}(\.\d{1,3}){3}(:\d{1,5})?""")

internal sealed interface Guarded {
    data class Ok(val phone: PairedPhone?, val token: String?) : Guarded
    data class Reject(val response: LocalHttpServer.Response) : Guarded
}

internal fun isPublicPath(path: String): Boolean = path in PUBLIC_PATHS

internal class WebGuard(
    private val verify: suspend (String) -> PairedPhone?,
    private val available: () -> Boolean = { true },
    private val ownAddress: () -> String?,
) {
    suspend fun check(request: Request): Guarded {
        if (!fromHomeNetwork(request.remote)) {
            return reject(403, "Only devices on your home network can use this page.")
        }
        if (!hostIsAddress(request.headers["host"])) return reject(421, "Open this page using the TV's address.")
        if (request.method !in READ_METHODS && request.headers[WRITE_HEADER] != "1") return reject(403, "Request not allowed.")
        if (!available()) return reject(403, "Select a profile on the TV first.")
        if (isPublicPath(request.path)) return Guarded.Ok(null, null)
        val token = cookieValue(request.headers["cookie"], COOKIE_NAME) ?: return pairFirst()
        val phone = verify(token) ?: return pairFirst()
        return Guarded.Ok(phone, token)
    }

    private fun fromHomeNetwork(remote: InetAddress?): Boolean =
        remote != null && (remote.isLoopbackAddress || remote.isSiteLocalAddress || remote.isLinkLocalAddress)

    private fun hostIsAddress(host: String?): Boolean {
        if (host == null) return false
        if (IPV4_HOST.matches(host)) return true
        val own = ownAddress() ?: return false
        return host.startsWith(own) && PORT_SUFFIX.matches(host.removePrefix(own))
    }

    private fun cookieValue(header: String?, name: String): String? =
        header?.split(';')
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')
            ?.takeIf { it.isNotEmpty() }

    private fun pairFirst() = reject(401, "pair")

    private fun reject(status: Int, message: String) = Guarded.Reject(
        LocalHttpServer.Response(status, """{"error":"$message"}""", "application/json; charset=utf-8"),
    )
}
