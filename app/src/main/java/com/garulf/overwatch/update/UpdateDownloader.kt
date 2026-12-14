package com.garulf.overwatch.update

import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import okio.HashingSink
import okio.HashingSource
import okio.blackholeSink
import okio.Sink
import okio.buffer
import okio.sink
import okio.source
import kotlin.coroutines.coroutineContext

sealed interface DownloadResult {
    data class Verified(val apk: File, val dm: File) : DownloadResult
    data class Failed(val error: UpdateError, val retryable: Boolean) : DownloadResult
}

interface UpdateDownloads {
    suspend fun download(release: Release, progress: (bytes: Long, total: Long) -> Unit): DownloadResult

    fun clear()
}

class UpdateDownloader(
    private val http: OkHttpClient,
    private val root: File,
    private val signer: SignerCheck,
    private val openSink: (File) -> Sink = { it.sink() },
) : UpdateDownloads {
    override suspend fun download(release: Release, progress: (bytes: Long, total: Long) -> Unit): DownloadResult =
        withContext(Dispatchers.IO) {
            val folder = File(root, release.version.name)
            removeOtherFolders(keep = folder)
            var keepFolder = false
            try {
                cachedBuild(release, folder, progress)?.let {
                    keepFolder = true
                    return@withContext it
                }
                folder.deleteRecursively()
                folder.mkdirs()
                fetchAndVerify(release, folder, progress).also { keepFolder = it is DownloadResult.Verified }
            } catch (e: IOException) {
                failureFor(e)
            } finally {
                if (!keepFolder) folder.deleteRecursively()
            }
        }

    override fun clear() {
        root.listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun cachedBuild(release: Release, folder: File, progress: (Long, Long) -> Unit): DownloadResult? {
        return try {
            reuseVerified(release, folder, progress)
        } catch (e: IOException) {
            failureFor(e)
        }
    }

    private fun reuseVerified(release: Release, folder: File, progress: (Long, Long) -> Unit): DownloadResult.Verified? {
        val apk = File(folder, release.apk.name)
        val dm = File(folder, release.dm.name)
        if (!apk.isFile || !dm.isFile) return null
        val sums = parseSums(fetchText(release.sums))
        val matches = sums[release.apk.name] == sha256Of(apk) && sums[release.dm.name] == sha256Of(dm) &&
            signer.matchesInstalled(apk)
        if (!matches) return null
        val total = release.apk.size + release.dm.size
        progress(total, total)
        return DownloadResult.Verified(apk, dm)
    }

    private fun sha256Of(file: File): String =
        HashingSource.sha256(file.source()).use { hashing ->
            hashing.buffer().readAll(blackholeSink())
            hashing.hash.hex()
        }

    private suspend fun fetchAndVerify(
        release: Release,
        folder: File,
        progress: (Long, Long) -> Unit,
    ): DownloadResult {
        val sums = parseSums(fetchText(release.sums))
        val total = release.apk.size + release.dm.size
        val apk = File(folder, release.apk.name)
        val dm = File(folder, release.dm.name)
        val apkHash = fetchFile(release.apk, apk, 0, total, progress)
        val dmHash = fetchFile(release.dm, dm, release.apk.size, total, progress)
        val hashesMatch = sums[release.apk.name] == apkHash && sums[release.dm.name] == dmHash
        return when {
            !hashesMatch -> DownloadResult.Failed(UpdateError.VERIFY, retryable = false)
            !signer.matchesInstalled(apk) -> DownloadResult.Failed(UpdateError.SIGNATURE, retryable = false)
            else -> DownloadResult.Verified(apk, dm)
        }
    }

    private fun fetchText(asset: Asset): String = get(asset) { it.source().readUtf8() }

    private suspend fun fetchFile(
        asset: Asset,
        target: File,
        offset: Long,
        total: Long,
        progress: (Long, Long) -> Unit,
    ): String {
        val part = File(target.parentFile, target.name + ".part")
        val hash = get(asset) { body ->
            val hashing = HashingSink.sha256(openSink(part))
            hashing.buffer().use { copy(body.source(), it, offset, total, progress) }
            hashing.hash.hex()
        }
        if (!part.renameTo(target)) throw IOException("could not move ${part.name} into place")
        return hash
    }

    private suspend fun copy(
        source: okio.Source,
        sink: okio.BufferedSink,
        offset: Long,
        total: Long,
        progress: (Long, Long) -> Unit,
    ) {
        val chunk = Buffer()
        var copied = 0L
        while (true) {
            coroutineContext.ensureActive()
            val read = source.read(chunk, CHUNK_BYTES)
            if (read == -1L) break
            sink.write(chunk, read)
            copied += read
            progress(offset + copied, total)
        }
    }

    private inline fun <T> get(asset: Asset, read: (okhttp3.ResponseBody) -> T): T {
        val request = Request.Builder().url(asset.url).header("User-Agent", UPDATER_USER_AGENT).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for ${asset.name}")
            return read(response.body)
        }
    }

    private fun parseSums(text: String): Map<String, String> =
        text.lineSequence()
            .map { it.trim().split(Regex("\\s+"), limit = 2) }
            .filter { it.size == 2 }
            .associate { (hash, name) -> name.removePrefix("*") to hash.lowercase() }

    private fun failureFor(e: IOException): DownloadResult.Failed {
        val message = e.message.orEmpty()
        val diskFull = "ENOSPC" in message || "No space left" in message
        return DownloadResult.Failed(if (diskFull) UpdateError.DISK_FULL else UpdateError.NETWORK, retryable = true)
    }

    private fun removeOtherFolders(keep: File) {
        root.listFiles()?.filter { it != keep }?.forEach { it.deleteRecursively() }
    }

    private companion object {
        const val CHUNK_BYTES = 64L * 1024
    }
}
