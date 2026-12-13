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
    private var channels = mutableListOf<String>()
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
            onChannels = { channels += it },
            onDownload = { downloads++ },
        )
        port = server.start()
    }

    @After
    fun tearDown() = server.stop()

    private fun url(path: String) = "http://127.0.0.1:$port$path"

    private fun get(path: String) = client.newCall(Request.Builder().url(url(path)).build()).execute()

    private fun post(body: String, withCode: String? = code, path: String = "/backup") = client.newCall(
        Request.Builder().url(url(path))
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

    private fun runUnderNode(steps: String): String {
        val node = System.getenv("PATH").orEmpty().split(java.io.File.pathSeparator)
            .filter { it.isNotBlank() }
            .map { java.io.File(it, "node") }
            .firstOrNull { it.isFile && it.canExecute() }?.absolutePath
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
                const calls = [];
                const sandbox = { document: { getElementById: el }, fetch: (url, opts) => { calls.push([url, opts]); return Promise.resolve({ ok: true, text: () => Promise.resolve('Check the TV') }); } };
                vm.createContext(sandbox);
                vm.runInContext(fs.readFileSync(process.argv[2], 'utf8'), sandbox);
                if ('status' in sandbox) { console.log('GLOBAL_STATUS'); process.exit(1); }
                """.trimIndent() + "\n" + steps,
            )
        }
        val process = ProcessBuilder(node, harness.path, scriptFile.path).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText().trim()
        process.waitFor()
        dir.deleteRecursively()
        return output
    }

    @Test
    fun pageScriptReportsStatusUnderNode() {
        val output = runUnderNode(
            """
            el('upload').handlers.click();
            if (el('status').textContent !== 'Choose a file first.') { console.log('NO_MESSAGE'); process.exit(1); }
            el('file').files = [{}];
            el('upload').handlers.click();
            setTimeout(() => { console.log(el('status').textContent); }, 20);
            """.trimIndent(),
        )
        assertEquals("Check the TV", output)
    }

    @Test
    fun channelsScriptReportsUnderNode() {
        val output = runUnderNode(
            """
            el('addChannels').handlers.click();
            console.log(el('status').textContent);
            el('code').value = '424242';
            el('channels').value = 'UC0000000000000000000001';
            el('addChannels').handlers.click();
            setTimeout(() => {
              console.log(el('status').textContent);
              console.log(calls[0][0] + ' ' + calls[0][1].method + ' ' + calls[0][1].headers['X-Overwatch-Code'] + ' ' + calls[0][1].body);
            }, 20);
            """.trimIndent(),
        )
        assertEquals(
            "Paste channels or choose a file first.\nCheck the TV\n/channels POST 424242 UC0000000000000000000001",
            output,
        )
    }

    @Test
    fun channelsScriptSendsTheFileWhenBothAreGivenUnderNode() {
        val output = runUnderNode(
            """
            el('code').value = '424242';
            el('channels').value = 'UC0000000000000000000001';
            const file = { name: 'subscriptions.csv' };
            el('channelsFile').files = [file];
            el('addChannels').handlers.click();
            setTimeout(() => { console.log(calls[0][1].body === file); }, 20);
            """.trimIndent(),
        )
        assertEquals("true", output)
    }

    @Test
    fun channelsGoToConfirmation() {
        post("UC0000000000000000000001", path = "/channels").use {
            assertEquals(202, it.code)
            assertEquals("Check the TV to add the channels.", it.body.string())
        }
        assertEquals(listOf("UC0000000000000000000001"), channels)
        assertTrue(uploads.isEmpty())
    }

    @Test
    fun channelsNeedCode() {
        post("UC0000000000000000000001", withCode = "000000", path = "/channels").use { assertEquals(403, it.code) }
        post("UC0000000000000000000001", withCode = null, path = "/channels").use { assertEquals(403, it.code) }
        assertTrue(channels.isEmpty())
    }

    @Test
    fun channelsOverLimitRefused() {
        post("x".repeat(1_048_576 + 1), path = "/channels").use { assertEquals(413, it.code) }
        assertTrue(channels.isEmpty())
    }

    @Test
    fun pageHasChannelsForm() {
        val page = get("/").use { it.body.string() }
        assertTrue(page.contains("id=\"channels\""))
        assertTrue(page.contains("fetch('/channels'"))
    }
}
