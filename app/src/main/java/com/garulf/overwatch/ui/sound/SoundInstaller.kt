package com.garulf.overwatch.ui.sound

import android.util.Log
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

private const val SOUND_PACKAGE = "steamui_websrc_sounds_all"
private const val SOUNDS_IN_PACKAGE = "steamui/sounds/"
private const val STEAM_HEADER_BYTES = 20
private val ZIP_LOCAL_HEADER = byteArrayOf(0x50, 0x4b, 0x03, 0x04)
private val FIRST_RETRY = 30.seconds
private val LONGEST_RETRY = 60.minutes

data class PackageFile(val name: String, val sha256: String)

class SteamSoundSource(
    val cdn: HttpUrl = "https://client-update.steamstatic.com/".toHttpUrl(),
    val manifest: HttpUrl =
        "https://raw.githubusercontent.com/SteamDatabase/SteamTracking/master/ClientManifest/steam_client_steamrt64".toHttpUrl(),
    val pinned: PackageFile = PackageFile(
        "$SOUND_PACKAGE.zip.74727ca40ef88c5012bb631488fd285418dce825",
        "c823bd39d234e7d9a5fdb5ec6605eae3f175e52bb847725e8826ff526a61641c",
    ),
)

/**
 * Valve's UI sounds can't ship in the APK, so each TV downloads them once from Steam's
 * update CDN, the same package the Steam client installs.
 */
class SoundInstaller(
    private val http: OkHttpClient,
    private val dir: File,
    private val source: SteamSoundSource = SteamSoundSource(),
) {
    fun file(sound: UiSound): File = File(dir, "${sound.file}.wav")

    fun installed(): Boolean = UiSound.entries.all { file(it).isFile }

    suspend fun installEventually(pause: suspend (Duration) -> Unit = { delay(it) }) {
        var wait = FIRST_RETRY
        while (true) {
            try {
                install()
                return
            } catch (e: IOException) {
                Log.w("SoundInstaller", "Could not install the UI sounds, retrying in $wait: ${e.message}")
            }
            pause(wait)
            wait = (wait * 2).coerceAtMost(LONGEST_RETRY)
        }
    }

    suspend fun install() = withContext(Dispatchers.IO) {
        if (installed()) return@withContext
        extract(download())
    }

    private fun download(): ByteArray {
        val pinned = try {
            fetch(source.cdn.resolve(source.pinned.name)!!)
        } catch (_: IOException) {
            null
        }
        if (pinned != null) return pinned.verified(source.pinned.sha256)
        val current = parseManifestEntry(fetch(source.manifest).decodeToString(), SOUND_PACKAGE)
            ?: throw IOException("$SOUND_PACKAGE is not in the Steam client manifest")
        return fetch(source.cdn.resolve(current.name)!!).verified(current.sha256)
    }

    private fun fetch(url: HttpUrl): ByteArray =
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("$url returned ${response.code}")
            response.body.bytes()
        }

    private fun ByteArray.verified(expected: String): ByteArray {
        val actual = MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }
        if (!actual.equals(expected, ignoreCase = true)) throw IOException("sha256 mismatch: expected $expected, got $actual")
        return this
    }

    private fun ByteArray.openZip(): ZipInputStream {
        // Valve's checksum covers the prefix, but ZipInputStream needs the first local file header.
        fun startsAt(offset: Int) = ZIP_LOCAL_HEADER.indices.all { getOrNull(offset + it) == ZIP_LOCAL_HEADER[it] }
        val start = when {
            startsAt(0) -> 0
            startsAt(STEAM_HEADER_BYTES) -> STEAM_HEADER_BYTES
            else -> throw IOException("No ZIP header in the Steam sound package")
        }
        return ZipInputStream(inputStream(start, size - start))
    }

    private fun extract(archive: ByteArray) {
        val wanted = UiSound.entries.associateBy { "$SOUNDS_IN_PACKAGE${it.file}.wav" }
        val staging = File(dir.parentFile, "${dir.name}.partial").apply {
            deleteRecursively()
            mkdirs()
        }
        try {
            archive.openZip().use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry ->
                    val sound = wanted[entry.name] ?: return@forEach
                    File(staging, file(sound).name).outputStream().use { zip.copyTo(it) }
                }
            }
            val missing = UiSound.entries.filterNot { File(staging, file(it).name).isFile }
            if (missing.isNotEmpty()) throw IOException("the package has no ${missing.joinToString { it.file }}")
            dir.mkdirs()
            UiSound.entries.forEach { sound ->
                if (!File(staging, file(sound).name).renameTo(file(sound))) throw IOException("could not move ${sound.file}")
            }
        } finally {
            staging.deleteRecursively()
        }
    }
}

private val quoted = Regex("\"([^\"]*)\"")

fun parseManifestEntry(manifest: String, packageName: String): PackageFile? {
    val lines = manifest.lineSequence().map(String::trim)
        .dropWhile { it != "\"$packageName\"" }
        .drop(1)
        .takeWhile { it != "}" }
        .map { line -> quoted.findAll(line).map { it.groupValues[1] }.toList() }
        .filter { it.size == 2 }
        .associate { (key, value) -> key to value }
    val file = lines["file"] ?: return null
    val sha = lines["sha2"] ?: return null
    return PackageFile(file, sha)
}
