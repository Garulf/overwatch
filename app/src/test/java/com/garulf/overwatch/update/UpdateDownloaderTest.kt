package com.garulf.overwatch.update

import java.io.File
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import okio.ByteString.Companion.toByteString
import okio.Sink
import okio.sink
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateDownloaderTest {
    @get:Rule val temp = TemporaryFolder()

    private val server = MockWebServer()
    private val routes = mutableMapOf<String, MockResponse>()
    private val requested = mutableListOf<String>()
    private lateinit var root: File
    private var signerMatches = true

    private val apkName = "overwatch-0.23.0.apk"
    private val dmName = "overwatch-0.23.0.dm"
    private var apkBytes = "apk-contents".toByteArray()
    private var dmBytes = "dm-contents".toByteArray()

    @Before
    fun setUp() {
        root = temp.newFolder("updates")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requested += request.path.orEmpty()
                return routes[request.path] ?: MockResponse().setResponseCode(404)
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun sha256(bytes: ByteArray) = bytes.toByteString().sha256().hex()

    private fun serveAll(sums: String = "${sha256(apkBytes)}  $apkName\n${sha256(dmBytes)}  $dmName\n") {
        routes["/apk"] = MockResponse().setBody(Buffer().write(apkBytes))
        routes["/dm"] = MockResponse().setBody(Buffer().write(dmBytes))
        routes["/sums"] = MockResponse().setBody(sums)
    }

    private fun release() = Release(
        version = ReleaseVersion("0.23.0", null),
        title = "0.23.0",
        notes = "",
        publishedAt = Instant.EPOCH,
        apk = Asset(apkName, server.url("/apk"), apkBytes.size.toLong()),
        dm = Asset(dmName, server.url("/dm"), dmBytes.size.toLong()),
        sums = Asset("SHA256SUMS", server.url("/sums"), 0),
    )

    private fun downloader(openSink: (File) -> Sink = { it.sink() }) =
        UpdateDownloader(OkHttpClient(), root, { signerMatches }, openSink)

    private fun leftovers() = root.walkTopDown().filter { it.isFile }.toList()

    @Test
    fun verifiesBothFiles() = runTest {
        serveAll()
        val result = downloader().download(release()) { _, _ -> } as DownloadResult.Verified
        assertEquals(File(root, "0.23.0/$apkName"), result.apk)
        assertEquals(File(root, "0.23.0/$dmName"), result.dm)
        assertEquals(sha256(apkBytes), sha256(result.apk.readBytes()))
        assertEquals(sha256(dmBytes), sha256(result.dm.readBytes()))
        assertTrue(leftovers().none { it.name.endsWith(".part") })
    }

    @Test
    fun reusesAVerifiedFolderWithoutDownloading() = runTest {
        serveAll()
        downloader().download(release()) { _, _ -> }
        requested.clear()
        val reports = mutableListOf<Pair<Long, Long>>()

        val result = downloader().download(release()) { bytes, total -> reports += bytes to total }

        assertTrue(result is DownloadResult.Verified)
        assertEquals(listOf("/sums"), requested)
        val total = (apkBytes.size + dmBytes.size).toLong()
        assertEquals(listOf(total to total), reports)
    }

    @Test
    fun keepsTheCachedFolderWhenSumsCannotBeFetched() = runTest {
        serveAll()
        val first = downloader().download(release()) { _, _ -> } as DownloadResult.Verified
        routes.remove("/sums")

        val result = downloader().download(release()) { _, _ -> }

        assertEquals(DownloadResult.Failed(UpdateError.NETWORK, retryable = true), result)
        assertTrue(first.apk.isFile && first.dm.isFile)
    }

    @Test
    fun redownloadsWhenTheCachedFileNoLongerMatches() = runTest {
        serveAll()
        val first = downloader().download(release()) { _, _ -> } as DownloadResult.Verified
        first.apk.writeText("tampered")
        requested.clear()

        val result = downloader().download(release()) { _, _ -> } as DownloadResult.Verified

        assertEquals(sha256(apkBytes), sha256(result.apk.readBytes()))
        assertEquals(listOf("/sums", "/sums", "/apk", "/dm"), requested)
    }

    @Test
    fun hashMismatchIsVerifyError() = runTest {
        serveAll(sums = "${"0".repeat(64)}  $apkName\n${sha256(dmBytes)}  $dmName\n")
        val result = downloader().download(release()) { _, _ -> }
        assertEquals(DownloadResult.Failed(UpdateError.VERIFY, retryable = false), result)
        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun missingSumsLineIsVerifyError() = runTest {
        serveAll(sums = "${sha256(apkBytes)}  $apkName\n")
        val result = downloader().download(release()) { _, _ -> }
        assertEquals(DownloadResult.Failed(UpdateError.VERIFY, retryable = false), result)
        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun wrongSignerIsSignatureError() = runTest {
        serveAll()
        signerMatches = false
        val result = downloader().download(release()) { _, _ -> }
        assertEquals(DownloadResult.Failed(UpdateError.SIGNATURE, retryable = false), result)
        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun assetGoneIsRetryable() = runTest {
        serveAll()
        routes.remove("/dm")
        val result = downloader().download(release()) { _, _ -> }
        assertEquals(DownloadResult.Failed(UpdateError.NETWORK, retryable = true), result)
        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun diskFullCleansUp() = runTest {
        serveAll()
        val full = downloader { file ->
            if (file.name.startsWith(dmName)) throw IOException("write failed: ENOSPC (No space left on device)")
            file.sink()
        }
        val result = full.download(release()) { _, _ -> }
        assertEquals(DownloadResult.Failed(UpdateError.DISK_FULL, retryable = true), result)
        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun reportsProgressAgainstAssetSizes() = runTest {
        serveAll()
        val reports = mutableListOf<Pair<Long, Long>>()
        downloader().download(release()) { bytes, total -> reports += bytes to total }
        val total = (apkBytes.size + dmBytes.size).toLong()
        assertTrue(reports.all { it.second == total })
        assertEquals(total, reports.last().first)
        assertEquals(reports.map { it.first }.sorted(), reports.map { it.first })
    }

    @Test
    fun removesOlderVersionFolders() = runTest {
        File(root, "0.22.0").apply { mkdirs() }.resolve("overwatch-0.22.0.apk").writeText("old")
        serveAll()
        downloader().download(release()) { _, _ -> }
        assertFalse(File(root, "0.22.0").exists())
        assertTrue(File(root, "0.23.0").isDirectory)
    }

    @Test
    fun clearRemovesEverything() = runTest {
        serveAll()
        val downloader = downloader()
        downloader.download(release()) { _, _ -> }
        downloader.clear()
        assertTrue(leftovers().isEmpty())
    }

    @Test
    fun streamsToDisk() = runTest {
        apkBytes = ByteArray(20 * 1024 * 1024) { (it * 31).toByte() }
        serveAll()
        val reports = mutableListOf<Long>()
        val result = downloader().download(release()) { bytes, _ -> reports += bytes } as DownloadResult.Verified
        assertEquals(apkBytes.size.toLong(), result.apk.length())
        assertEquals(sha256(apkBytes), sha256(result.apk.readBytes()))
        assertTrue(reports.size > 1)
        assertEquals(reports.sorted().distinct(), reports)
    }

    @Test
    fun signerDigestsMatchRegardlessOfOrder() {
        val a = byteArrayOf(1, 2, 3)
        val b = byteArrayOf(4, 5, 6)
        assertTrue(sameSigners(listOf(a, b), listOf(b, a)))
        assertFalse(sameSigners(listOf(a), listOf(b)))
        assertFalse(sameSigners(listOf(a), listOf(a, b)))
        assertFalse(sameSigners(emptyList(), emptyList()))
    }
}
