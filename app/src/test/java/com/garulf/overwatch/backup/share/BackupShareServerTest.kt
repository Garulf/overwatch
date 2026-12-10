package com.garulf.overwatch.backup.share

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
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
    fun stopClosesTheListeningSocket() {
        val listening = checkNotNull(server.listeningSocket)
        assertTrue(!listening.isClosed)
        server.stop()
        assertTrue(listening.isClosed)
    }

    @Test
    fun stoppedServerCannotBeStartedAgain() {
        server.stop()
        assertThrows(IllegalStateException::class.java) { server.start() }
    }

    @Test
    fun pageScriptDeclaresNoGlobalNamedStatus() {
        val script = SHARE_PAGE_HTML.substringAfter("<script>").substringBefore("</script>")
        assertTrue(!Regex("""^\s*var\s+status\b""", RegexOption.MULTILINE).containsMatchIn(script))
        assertTrue(script.trimStart().startsWith("(function"))
    }

    @Test
    fun pageScriptReportsStatusUnderNode() {
        val node = listOf("/usr/local/bin/node", "/usr/bin/node").firstOrNull { java.io.File(it).canExecute() }
        org.junit.Assume.assumeTrue("node not installed", node != null)
        val script = SHARE_PAGE_HTML.substringAfter("<script>").substringBefore("</script>")
        val dir = java.nio.file.Files.createTempDirectory("share-page").toFile()
        val scriptFile = java.io.File(dir, "page.js").apply { writeText(script) }
        val harness = java.io.File(dir, "run.js").apply {
            writeText(
                """
                const vm = require('vm'); const fs = require('fs');
                const els = {};
                const el = id => els[id] || (els[id] = { id, value: '', textContent: '', className: '', files: [], handlers: {},
                  addEventListener(t, f) { this.handlers[t] = f; } });
                const sandbox = { document: { getElementById: el }, fetch: () => Promise.resolve({ ok: true, text: () => Promise.resolve('Check the TV') }) };
                vm.createContext(sandbox);
                vm.runInContext(fs.readFileSync(process.argv[2], 'utf8'), sandbox);
                if ('status' in sandbox) { console.log('GLOBAL_STATUS'); process.exit(1); }
                el('upload').handlers.click();
                if (el('status').textContent !== 'Choose a file first.') { console.log('NO_MESSAGE'); process.exit(1); }
                el('file').files = [{}];
                el('upload').handlers.click();
                setTimeout(() => { console.log(el('status').textContent); }, 20);
                """.trimIndent(),
            )
        }
        val process = ProcessBuilder(node, harness.path, scriptFile.path).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText().trim()
        process.waitFor()
        dir.deleteRecursively()
        assertEquals("Check the TV", output)
    }
}
