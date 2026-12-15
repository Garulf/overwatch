package com.garulf.overwatch.ui.sound

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SoundInstallerTest {
    private val server = MockWebServer()
    private val routes = mutableMapOf<String, MockResponse>()
    private lateinit var dir: File

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = routes[request.path] ?: MockResponse().setResponseCode(404)
        }
        server.start()
        dir = File(Files.createTempDirectory("sounds").toFile(), "sfx")
    }

    @After
    fun stop() {
        server.shutdown()
        dir.parentFile?.deleteRecursively()
    }

    private fun installer(pinnedSha: String = sha256(fullPackage)) = SoundInstaller(
        http = OkHttpClient(),
        dir = dir,
        source = SteamSoundSource(
            cdn = server.url("/cdn/"),
            manifest = server.url("/manifest"),
            pinned = PackageFile("pinned.zip", pinnedSha),
        ),
    )

    private fun serve(path: String, bytes: ByteArray) {
        routes[path] = MockResponse().setBody(Buffer().write(bytes))
    }

    @Test
    fun installsEverySoundFromThePinnedPackage() = runTest {
        serve("/cdn/pinned.zip", fullPackage)

        installer().install()

        assertEquals(UiSound.entries.map { "${it.file}.wav" }.sorted(), dir.list()!!.sorted())
        assertArrayEquals(wav(UiSound.TOAST), File(dir, "deck_ui_toast.wav").readBytes())
    }

    @Test
    fun installsNavigationSoundsFromSteamsPrefixedZip() = runTest {
        val steamPackage = ByteArray(20) { it.toByte() } + fullPackage
        serve("/cdn/pinned.zip", steamPackage)
        val installer = installer(sha256(steamPackage))

        installer.install()

        assertTrue(installer.installed())
        for (sound in listOf(UiSound.BASIC_NAV, UiSound.FAILED_NAV)) {
            assertArrayEquals(wav(sound), installer.file(sound).readBytes())
        }
    }

    @Test
    fun refusesAPackageWhoseHashDoesNotMatch() = runTest {
        serve("/cdn/pinned.zip", fullPackage)

        assertFailsWithIo { installer(pinnedSha = "0".repeat(64)).install() }
        assertFalse(installer().installed())
        assertEquals(emptyList<String>(), dir.list()?.toList().orEmpty())
    }

    @Test
    fun findsTheCurrentPackageInSteamTrackingWhenThePinnedOneIsGone() = runTest {
        serve("/cdn/current.zip", fullPackage)
        serve("/manifest", manifest(file = "current.zip", sha = sha256(fullPackage)).toByteArray())

        installer().install()

        assertTrue(installer().installed())
    }

    @Test
    fun refusesAPackageMissingASound() = runTest {
        val partial = zip(UiSound.entries - UiSound.LAUNCH_GAME)
        serve("/cdn/pinned.zip", partial)

        assertFailsWithIo { installer(sha256(partial)).install() }
        assertFalse(installer().installed())
    }

    @Test
    fun downloadsNothingOnceInstalled() = runTest {
        serve("/cdn/pinned.zip", fullPackage)
        installer().install()
        val requests = server.requestCount

        installer().install()

        assertEquals(requests, server.requestCount)
    }

    @Test
    fun keepsRetryingWithLongerPausesUntilItWorks() = runTest {
        val pauses = mutableListOf<Duration>()
        val installer = installer()

        installer.installEventually { pause ->
            pauses += pause
            if (pauses.size == 8) serve("/cdn/pinned.zip", fullPackage)
        }

        assertTrue(installer.installed())
        assertEquals(
            listOf(30.seconds, 1.minutes, 2.minutes, 4.minutes, 8.minutes, 16.minutes, 32.minutes, 60.minutes),
            pauses,
        )
    }

    @Test
    fun readsAPackageFromTheSteamClientManifest() {
        assertEquals(
            PackageFile("current.zip", "abc123"),
            parseManifestEntry(manifest(file = "current.zip", sha = "abc123"), "steamui_websrc_sounds_all"),
        )
        assertEquals(null, parseManifestEntry(manifest(file = "current.zip", sha = "abc123"), "missing_package"))
    }

    private suspend fun assertFailsWithIo(block: suspend () -> Unit) {
        val error = runCatching { block() }.exceptionOrNull()
        assertTrue("expected an IOException, got $error", error is IOException)
    }

    private companion object {
        fun wav(sound: UiSound) = "RIFF ${sound.file}".toByteArray()

        fun zip(sounds: Collection<UiSound>): ByteArray {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("steamui/sounds/deck_ui_unused.wav"))
                zip.write("unused".toByteArray())
                sounds.forEach { sound ->
                    zip.putNextEntry(ZipEntry("steamui/sounds/${sound.file}.wav"))
                    zip.write(wav(sound))
                }
            }
            return out.toByteArray()
        }

        val fullPackage = zip(UiSound.entries)

        fun sha256(bytes: ByteArray) =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        fun manifest(file: String, sha: String) = """
            "steam_client_steamrt64"
            {
            	"version"		"1700000000"
            	"steamui_websrc_all"
            	{
            		"file"		"steamui_websrc_all.zip.000"
            		"sha2"		"ffff"
            	}
            	"steamui_websrc_sounds_all"
            	{
            		"file"		"$file"
            		"size"		"4676203"
            		"sha2"		"$sha"
            	}
            }
        """.trimIndent()
    }
}
