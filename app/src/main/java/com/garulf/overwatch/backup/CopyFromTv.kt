package com.garulf.overwatch.backup

import com.garulf.overwatch.backup.share.FoundTv
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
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
        val call = http().newCall(Request.Builder().url(url).build())
        return try {
            withContext(io) { executeCancellably(call) }
        } catch (_: IOException) {
            CopyResult.Unreachable
        }
    }

    private suspend fun executeCancellably(call: Call): CopyResult = coroutineScope {
        val canceller = launch(Dispatchers.Unconfined) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            call.execute().use { read(it) }
        } finally {
            canceller.cancel()
        }
    }

    private fun read(response: Response): CopyResult =
        when (response.code) {
            200 -> readBody(response)
            403 -> CopyResult.WrongCode
            423 -> CopyResult.Locked
            else -> CopyResult.Unreachable
        }

    private fun readBody(response: Response): CopyResult {
        val body = response.body
        if (body.contentLength() > maxBytes) return CopyResult.TooLarge
        val source = body.source()
        source.request(maxBytes + 1)
        return if (source.buffer.size > maxBytes) CopyResult.TooLarge else CopyResult.Ok(source.readUtf8())
    }

    private fun backupUrl(tv: FoundTv, code: String): HttpUrl? =
        try {
            HttpUrl.Builder().scheme("http").host(tv.host).port(tv.port)
                .addPathSegment("backup").addQueryParameter("code", code).build()
        } catch (_: IllegalArgumentException) {
            null
        }
}
