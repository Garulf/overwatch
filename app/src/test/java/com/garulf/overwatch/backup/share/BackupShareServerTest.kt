package com.garulf.overwatch.backup.share

import java.net.ConnectException
import java.net.Socket
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class BackupShareServerTest {
    private val code = "424242"
    private var uploads = mutableListOf<String>()
    private var downloads = 0
    private val client = OkHttpClient()
    private lateinit var server: BackupShareServer
    private var port = 0

    @Before
    fun setUp() {
        server = BackupShareServer(
            gate = ShareGate(code),
            backupText = { """{"schemaVersion":1}""" },
            fileName = { "overwatch-backup-test.json" },
            onUpload = { uploads += it },
            onDownload = { downloads++ },
        )
        port = server.start()
    }

    @After
    fun tearDown() = server.stop()

    private fun url(path: String) = "http://127.0.0.1:$port$path"

    private fun get(path: String) = client.newCall(Request.Builder().url(url(path)).build()).execute()

    private fun post(body: String, withCode: String? = code) = client.newCall(
        Request.Builder().url(url("/backup"))
            .apply { if (withCode != null) header("X-Overwatch-Code", withCode) }
            .post(body.toRequestBody("application/json".toMediaType()))
            .build(),
    ).execute()

    @Test
    fun pageServed() {
        get("/").use {
            assertEquals(200, it.code)
            assertTrue(it.body.string().contains("Overwatch"))
        }
    }

    @Test
    fun pageMakesNoExternalRequests() {
        val page = get("/").use { it.body.string() }
        assertTrue(!Regex("""(src|href|action)\s*=\s*["']https?://""").containsMatchIn(page))
        assertTrue(!page.contains('\u2014'))
    }

    @Test
    fun downloadNeedsCode() {
        get("/backup").use { assertEquals(403, it.code) }
        get("/backup?code=$code").use {
            assertEquals(200, it.code)
            assertEquals("""{"schemaVersion":1}""", it.body.string())
            assertEquals("attachment; filename=\"overwatch-backup-test.json\"", it.header("Content-Disposition"))
        }
        assertEquals(1, downloads)
    }

    @Test
    fun uploadGoesToConfirmation() {
        val body = """{"schemaVersion":1,"device":"x"}"""
        post(body).use {
            assertEquals(202, it.code)
            assertEquals("Check the TV to finish the import.", it.body.string())
        }
        assertEquals(listOf(body), uploads)
    }

    @Test
    fun uploadWithWrongCodeRefused() {
        post("{}", withCode = "000000").use { assertEquals(403, it.code) }
        post("{}", withCode = null).use { assertEquals(403, it.code) }
        assertTrue(uploads.isEmpty())
    }

    @Test
    fun uploadOverLimitRefused() {
        post("x".repeat(1_048_576 + 1)).use { assertEquals(413, it.code) }
        assertTrue(uploads.isEmpty())
    }

    @Test
    fun uploadAtLimitAccepted() {
        post("x".repeat(1_048_576)).use { assertEquals(202, it.code) }
        assertEquals(1, uploads.size)
    }

    @Test
    fun lockedAfterFiveWrong() {
        repeat(5) { get("/backup?code=000000").use { r -> assertEquals(403, r.code) } }
        get("/backup?code=$code").use { assertEquals(423, it.code) }
        post("{}").use { assertEquals(423, it.code) }
        assertNull(uploads.firstOrNull())
    }

    @Test
    fun unknownPathIs404() {
        get("/nope").use { assertEquals(404, it.code) }
    }

    @Test
    fun stopClosesThePort() {
        server.stop()
        try {
            Socket("127.0.0.1", port).close()
            fail("port still open")
        } catch (_: ConnectException) {
        }
    }
}
