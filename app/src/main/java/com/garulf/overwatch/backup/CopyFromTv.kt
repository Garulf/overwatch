package com.garulf.overwatch.backup

import com.garulf.overwatch.backup.share.FoundTv
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

sealed interface CopyResult {
    data class Ok(val text: String) : CopyResult
    data object WrongCode : CopyResult
    data object Locked : CopyResult
    data object TooLarge : CopyResult
    data object Unreachable : CopyResult
}

fun copyFromTvClient(): OkHttpClient =
    OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

class CopyFromTv(
    private val http: () -> OkHttpClient,
    private val maxBytes: Long = 1_048_576,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun download(tv: FoundTv, code: String): CopyResult {
        val url = backupUrl(tv, code) ?: return CopyResult.Unreachable
        return try {
            http().newCall(Request.Builder().url(url).build()).await().use { read(it) }
        } catch (_: IOException) {
            CopyResult.Unreachable
        }
    }

    private suspend fun read(response: Response): CopyResult =
        when (response.code) {
            200 -> withContext(io) { readBody(response) }
            403 -> CopyResult.WrongCode
            423 -> CopyResult.Locked
            else -> CopyResult.Unreachable
        }

    private fun readBody(response: Response): CopyResult =
        try {
            val body = response.body
            val source = body.source()
            source.request(maxBytes + 1)
            if (body.contentLength() > maxBytes || source.buffer.size > maxBytes) CopyResult.TooLarge else CopyResult.Ok(source.readUtf8())
        } catch (_: IOException) {
            CopyResult.Unreachable
        }

    private fun backupUrl(tv: FoundTv, code: String): HttpUrl? =
        try {
            HttpUrl.Builder().scheme("http").host(tv.host).port(tv.port)
                .addPathSegment("backup").addQueryParameter("code", code).build()
        } catch (_: IllegalArgumentException) {
            null
        }
}

private suspend fun Call.await(): Response =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                continuation.resume(response)
            }
        })
    }
