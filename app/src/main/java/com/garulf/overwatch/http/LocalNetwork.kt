package com.garulf.overwatch.http

import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Response

private class LocalDns(private val message: String) : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        Dns.SYSTEM.lookup(hostname).filter {
            it.isSiteLocalAddress || it.isLinkLocalAddress || it.isLoopbackAddress ||
                (it.address.size == 16 && (it.address[0].toInt() and 0xfe) == 0xfc)
        }.ifEmpty { throw UnknownHostException(message) }
}

internal fun OkHttpClient.Builder.localNetworkOnly(message: String): OkHttpClient.Builder {
    val local = LocalDns(message)
    return proxy(Proxy.NO_PROXY).dns(local).addInterceptor { chain ->
        // OkHttp can skip Dns.lookup for literal addresses.
        val host = chain.request().url.host
        if (':' in host || host.all { it.isDigit() || it == '.' }) local.lookup(host)
        chain.proceed(chain.request())
    }
}

internal suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

        override fun onResponse(call: Call, response: Response) =
            continuation.resume(response) { _, value, _ -> value.close() }
    })
}
