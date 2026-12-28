package com.garulf.overwatch.cameras

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class FakeCameras(var cameras: List<Camera>) : CameraSource {
    var clips = emptyList<Clip>()
    var dead = emptySet<String>()
    var down = false
    var cameraReads = 0
    var clipReads = 0
    var deadReads = 0
    var askedClips = emptyList<String>()

    private fun <T> answer(value: T): T = if (down) throw FrigateFailure("Down") else value

    override suspend fun cameras(): List<Camera> = answer(cameras).also { cameraReads++ }
    override suspend fun clips(cameras: List<Camera>): List<Clip> = answer(clips).also {
        clipReads++
        askedClips = cameras.map { camera -> camera.id }
    }
    override suspend fun deadCameras(): Set<String> = answer(dead).also { deadReads++ }
    override suspend fun still(camera: String, height: Int): ByteArray? = answer(byteArrayOf(1))
}

@OptIn(ExperimentalCoroutinesApi::class)
class CameraPageTest {
    private val porch = Camera("porch", "Porch")
    private val shed = Camera("shed", "Shed")
    private val clip = Clip("1", "porch", 10.0, 20.0, true, null, emptyList())
    private val source = FakeCameras(listOf(porch, shed)).apply { clips = listOf(clip) }

    @Test
    fun camerasRefreshEveryTenSecondsAndClipsEveryThirty() = runTest {
        val page = CameraPage(source) { currentTime }
        backgroundScope.launch { page.watch(withClips = true) }
        runCurrent()
        assertEquals(listOf(porch, shed), page.state.value.cameras)
        assertEquals(listOf(clip), page.state.value.clips)
        assertEquals(listOf("porch", "shed"), source.askedClips)
        advanceTimeBy(30_001)
        assertEquals(4, source.cameraReads)
        assertEquals(2, source.clipReads)
    }

    @Test
    fun aSwitchedOffCameraShowsWithinTenSeconds() = runTest {
        val page = CameraPage(source) { currentTime }
        backgroundScope.launch { page.watch(withClips = false) }
        runCurrent()
        source.cameras = listOf(porch.copy(off = true), shed)
        advanceTimeBy(10_001)
        assertTrue(page.state.value.cameras!!.first().off)
        assertEquals(0, source.clipReads)
    }

    @Test
    fun switchedOffCameraLosesItsStream() = runTest {
        var streams = 0
        val video = VideoFeed { onFrame ->
            streams++
            onFrame()
            try {
                awaitCancellation()
            } finally {
                streams--
            }
        }
        val page = CameraPage(source) { currentTime }
        val feed = TileFeed(video, { page.still("porch", 200) }, { currentTime }, Mutex())
        backgroundScope.launch { page.play("porch", feed) }
        runCurrent()
        assertEquals(0, streams)
        val visit = launch { page.watch(withClips = false) }
        runCurrent()
        assertEquals(1, streams)
        assertTrue(feed.state.value.live)
        source.cameras = listOf(porch.copy(off = true), shed)
        advanceTimeBy(10_001)
        assertEquals(0, streams)
        assertEquals(TileState<ByteArray>(), feed.state.value)
        source.cameras = listOf(porch, shed)
        advanceTimeBy(10_001)
        assertEquals(1, streams)
        visit.cancel()
        runCurrent()
        assertEquals(0, streams)
    }

    @Test
    fun nothingCountsAsFreshAfterThePageWasClosed() = runTest {
        val page = CameraPage(source) { currentTime }
        val visit = launch { page.watch(withClips = false) }
        runCurrent()
        assertTrue(page.state.value.fresh)
        visit.cancel()
        runCurrent()
        assertFalse(page.state.value.fresh)
        source.down = true
        backgroundScope.launch { page.watch(withClips = false) }
        runCurrent()
        assertFalse(page.state.value.fresh)
        assertEquals("Down", page.state.value.error)
        source.down = false
        advanceTimeBy(10_001)
        assertTrue(page.state.value.fresh)
        assertNull(page.state.value.error)
    }

    @Test
    fun clipsOfACameraThatDisappearedLeaveAtOnce() = runTest {
        val page = CameraPage(source) { currentTime }
        backgroundScope.launch { page.watch(withClips = true) }
        runCurrent()
        source.cameras = listOf(porch.copy(clips = false), shed)
        advanceTimeBy(10_001)
        assertEquals(emptyList<Clip>(), page.state.value.clips)
    }

    @Test
    fun aDeadCameraGivesNoStillEvenOnTheFirstTry() = runTest {
        source.dead = setOf("shed")
        val page = CameraPage(source) { currentTime }
        val early = async { page.still("shed", 200) }
        runCurrent()
        assertFalse(early.isCompleted)
        backgroundScope.launch { page.watch(withClips = false) }
        runCurrent()
        assertNull(early.await())
        assertArrayEquals(byteArrayOf(1), page.still("porch", 200))
        source.down = true
        assertNull(page.still("porch", 200))
        assertNotNull(page.state.value.cameras)
    }

    @Test
    fun deadCamerasAreOnlyLookedUpWhileStillsAreShown() = runTest {
        val page = CameraPage(source) { currentTime }
        backgroundScope.launch { page.watch(withClips = false) }
        runCurrent()
        page.still("porch", 200)
        advanceTimeBy(60_000)
        assertEquals(2, source.deadReads)
        source.dead = setOf("porch")
        assertNull(page.still("porch", 200))
        assertEquals(3, source.deadReads)
        advanceTimeBy(10_001)
        assertEquals(4, source.deadReads)
    }
}
