package com.garulf.overwatch.cameras

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val CAMERAS_EVERY_MS = 10_000L
private const val CLIPS_EVERY_MS = 30_000L

internal data class CameraPageState(
    val cameras: List<Camera>? = null,
    val clips: List<Clip>? = null,
    val clipsFailed: Boolean = false,
    val error: String? = null,
    val fresh: Boolean = false,
)

internal class CameraPage(private val source: CameraSource, private val clock: () -> Long) {
    private val mutable = MutableStateFlow(CameraPageState())
    val state = mutable.asStateFlow()
    private val dead = MutableStateFlow<Set<String>?>(null)
    private var stillAt = 0L
    private var deadAt = 0L

    suspend fun watch(withClips: Boolean) {
        try {
            coroutineScope {
                launch { repeatEvery(CAMERAS_EVERY_MS, ::loadCameras) }
                launch { repeatEvery(CAMERAS_EVERY_MS, ::findDeadCameras) }
                if (withClips) launch {
                    mutable.first { it.fresh }
                    repeatEvery(CLIPS_EVERY_MS, ::loadClips)
                }
            }
        } finally {
            dead.value = null
            mutable.update { it.copy(fresh = false) }
        }
    }

    suspend fun play(camera: String, feed: TileFeed<*>) {
        mutable.map { page -> page.fresh && page.cameras.orEmpty().any { it.id == camera && !it.off } }
            .distinctUntilChanged()
            .collectLatest { wanted -> if (wanted) feed.run() }
    }

    suspend fun still(camera: String, height: Int): ByteArray? {
        val known = dead.value
        val outdated = known != null && isOver(stillAt) && isOver(deadAt)
        stillAt = clock()
        if (known != null && outdated) {
            dead.value = null
            readDeadCameras(known)
        }
        if (camera in dead.filterNotNull().first()) return null
        return try {
            source.still(camera, height)
        } catch (_: FrigateFailure) {
            null
        }
    }

    private suspend fun repeatEvery(periodMs: Long, block: suspend () -> Unit) {
        while (true) {
            block()
            delay(periodMs)
        }
    }

    private suspend fun loadCameras() {
        try {
            val cameras = source.cameras()
            val withClips = cameras.filter { it.clips }.map { it.id }.toSet()
            mutable.update { old ->
                old.copy(cameras = cameras, clips = old.clips?.filter { it.camera in withClips }, error = null, fresh = true)
            }
        } catch (failure: FrigateFailure) {
            mutable.update { it.copy(error = failure.reason) }
        }
    }

    private suspend fun loadClips() {
        try {
            val clips = source.clips(mutable.value.cameras.orEmpty())
            mutable.update { it.copy(clips = clips, clipsFailed = false) }
        } catch (_: FrigateFailure) {
            mutable.update { it.copy(clipsFailed = true) }
        }
    }

    private suspend fun findDeadCameras() {
        val known = dead.value
        if (known != null && (isOver(stillAt) || clock() - deadAt < CAMERAS_EVERY_MS)) return
        readDeadCameras(known.orEmpty())
    }

    private suspend fun readDeadCameras(known: Set<String>) {
        deadAt = clock()
        dead.value = try {
            source.deadCameras()
        } catch (_: FrigateFailure) {
            known
        }
    }

    private fun isOver(since: Long) = clock() - since > CAMERAS_EVERY_MS
}
