package com.garulf.overwatch.ui.sound

import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class FetchSteamSoundsScriptTest {
    private val repoRoot = File(System.getProperty("overwatch.repoRoot") ?: "..")
    private val script = File(repoRoot, "scripts/fetch-steam-sounds.sh")

    private fun onPath(tool: String) = ProcessBuilder("sh", "-c", "command -v $tool").start().waitFor() == 0

    @Test
    fun refusesAPackageWhoseHashDoesNotMatch() {
        assumeTrue(listOf("bash", "curl", "sha256sum", "unzip", "ffmpeg").all(::onPath))
        val work = Files.createTempDirectory("fetch-sounds").toFile()
        val notThePackage = File(work, "package.zip").apply { writeText("not Valve's sounds") }
        val out = File(work, "sfx")

        val process = ProcessBuilder("bash", script.path)
            .redirectErrorStream(true)
            .apply {
                environment()["SOUNDS_URL"] = notThePackage.toURI().toString()
                environment()["SOUNDS_OUT_DIR"] = out.path
                environment()["TMPDIR"] = work.path
            }
            .start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(60, TimeUnit.SECONDS))

        assertNotEquals(0, process.exitValue())
        assertTrue(output, "sha256 mismatch" in output)
        assertEquals(emptyList<String>(), out.list()?.toList().orEmpty())
        work.deleteRecursively()
    }
}
