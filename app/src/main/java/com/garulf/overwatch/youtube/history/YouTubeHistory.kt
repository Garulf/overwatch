package com.garulf.overwatch.youtube.history

import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MAX_ENTRIES = 100
private const val FORMAT_VERSION = 2
internal const val MAX_PLAYBACK_MS = 7 * 24 * 60 * 60_000L
private val videoIdPattern = Regex("[A-Za-z0-9_-]{11}")

internal fun canResumeVideo(positionMs: Long, durationMs: Long) = positionMs >= 5_000 && durationMs - positionMs > 5_000

data class HistoryEntry(
    val video: YouTubeVideo,
    val positionMs: Long,
    val durationMs: Long,
    val watchedAt: Long,
) {
    val canResume: Boolean get() = canResumeVideo(positionMs, durationMs)

    internal fun valid() = videoIdPattern.matches(video.videoId) && video.title.isNotBlank() &&
        video.title.length <= 1_024 && video.channelTitle.orEmpty().length <= 512 &&
        video.channelId.value.length <= 128 && durationMs in 1..MAX_PLAYBACK_MS &&
        positionMs in 0..durationMs && watchedAt >= 0
}

data class HistoryState(
    val enabled: Boolean = false,
    val entries: List<HistoryEntry> = emptyList(),
    val generation: Long = 0,
    val lookupEnabled: Boolean = false,
)

class YouTubeHistory(
    private val directory: File,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val profiles = ConcurrentHashMap<ProfileId, ProfileHistory>()

    private fun history(profile: ProfileId) = profiles.computeIfAbsent(profile) {
        val key = Base64.getUrlEncoder().withoutPadding().encodeToString(it.value.toByteArray())
        ProfileHistory(File(directory, "$key.history")).also { history ->
            scope.launch(Dispatchers.IO) { history.update { it } }
        }
    }

    fun observe(profile: ProfileId): StateFlow<HistoryState> = history(profile).state

    suspend fun current(profile: ProfileId): HistoryState = history(profile).update { it }

    suspend fun setEnabled(profile: ProfileId, enabled: Boolean) {
        history(profile).update {
            if (it.enabled == enabled) it else HistoryState(enabled = enabled, generation = it.generation + 1)
        }
    }

    suspend fun setLookupEnabled(profile: ProfileId, enabled: Boolean) {
        history(profile).update {
            if (!it.enabled || it.lookupEnabled == enabled) it
            else it.copy(lookupEnabled = enabled, generation = it.generation + 1)
        }
    }

    suspend fun clear(profile: ProfileId) {
        history(profile).update { it.copy(entries = emptyList(), generation = it.generation + 1) }
    }

    suspend fun remove(profile: ProfileId) {
        history(profile).update { HistoryState(generation = it.generation + 1) }
    }

    suspend fun record(profile: ProfileId, entry: HistoryEntry, generation: Long? = null) {
        if (!entry.valid()) return
        history(profile).update { current ->
            if (!current.enabled || generation != null && current.generation != generation) return@update current
            val remaining = current.entries.filterNot { it.video.videoId == entry.video.videoId }
            current.copy(entries = (listOf(entry) + remaining).take(MAX_ENTRIES))
        }
    }
}

private class ProfileHistory(private val file: File) {
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(HistoryState())
    private var loaded = false
    val state = mutable.asStateFlow()

    suspend fun update(change: (HistoryState) -> HistoryState): HistoryState = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!loaded) {
                mutable.value = read()
                loaded = true
            }
            val next = change(mutable.value)
            if (next != mutable.value) {
                write(next)
                mutable.value = next
            }
            next
        }
    }

    private fun read(): HistoryState {
        if (!file.exists()) return HistoryState()
        return try {
            DataInputStream(file.inputStream().buffered()).use { input ->
                val lookupEnabled = when (input.readInt()) {
                    1 -> false
                    FORMAT_VERSION -> input.readUnsignedByte() == 1
                    else -> return HistoryState()
                }
                val count = input.readInt()
                if (count !in 0..MAX_ENTRIES) return HistoryState()
                val entries = List(count) { input.readEntry() }
                if (entries.any { !it.valid() } || input.read() != -1) return HistoryState()
                HistoryState(enabled = true, entries = entries, lookupEnabled = lookupEnabled)
            }
        } catch (_: IOException) {
            HistoryState()
        }
    }

    private fun write(state: HistoryState) {
        val staging = file.resolveSibling(file.name + ".new")
        if (!state.enabled) {
            Files.deleteIfExists(staging.toPath())
            Files.deleteIfExists(file.toPath())
            return
        }
        file.parentFile?.mkdirs()
        try {
            staging.outputStream().use { stream ->
                val output = DataOutputStream(stream.buffered())
                output.writeInt(FORMAT_VERSION)
                output.writeBoolean(state.lookupEnabled)
                output.writeInt(state.entries.size)
                state.entries.forEach { output.writeEntry(it) }
                output.flush()
                stream.fd.sync()
            }
            Files.move(staging.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(staging.toPath())
        }
    }
}

private fun DataOutputStream.writeEntry(entry: HistoryEntry) {
    writeUTF(entry.video.videoId)
    writeUTF(entry.video.channelId.value)
    writeUTF(entry.video.channelTitle.orEmpty())
    writeUTF(entry.video.title)
    writeLong(entry.video.publishedAt)
    writeLong(entry.video.durationMs ?: 0L)
    writeLong(entry.positionMs)
    writeLong(entry.durationMs)
    writeLong(entry.watchedAt)
}

private fun DataInputStream.readEntry() = HistoryEntry(
    video = YouTubeVideo(
        videoId = readUTF(),
        channelId = ChannelId(readUTF()),
        channelTitle = readUTF().ifEmpty { null },
        title = readUTF(),
        publishedAt = readLong(),
        durationMs = readLong().takeIf { it > 0 },
    ),
    positionMs = readLong(),
    durationMs = readLong(),
    watchedAt = readLong(),
)
