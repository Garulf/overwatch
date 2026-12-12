package com.garulf.overwatch.ui.sound

import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

const val UI_SOUND_GAIN = 0.6f
private const val MAX_STREAMS = 4
private const val NORMAL_PRIORITY = 1
private const val NO_LOOP = 0
private const val NORMAL_RATE = 1f

interface SamplePool {
    /** Starts decoding [sound]; null when its file is not in the build. */
    fun load(sound: UiSound): Int?

    fun play(id: Int, gain: Float)

    fun setOnLoaded(listener: (id: Int, ok: Boolean) -> Unit)
}

/** Holds the decoded sounds. Plays nothing until every load has finished, and never a missing file. */
class SoundBank(private val pool: SamplePool) : SoundPlayer {
    private val ids = ConcurrentHashMap<UiSound, Int>()
    private val decoded = ConcurrentHashMap.newKeySet<Int>()
    private val finished = ConcurrentHashMap.newKeySet<Int>()

    @Volatile
    private var allRequested = false

    @Volatile
    private var ready = false

    init {
        pool.setOnLoaded { id, ok ->
            if (ok) decoded += id
            finished += id
            checkReady()
        }
    }

    fun loadAll() {
        UiSound.entries.forEach { sound -> pool.load(sound)?.let { ids[sound] = it } }
        allRequested = true
        checkReady()
    }

    override fun play(sound: UiSound) {
        if (!ready) return
        val id = ids[sound] ?: return
        if (id in decoded) pool.play(id, UI_SOUND_GAIN)
    }

    private fun checkReady() {
        if (allRequested && finished.containsAll(ids.values)) ready = true
    }
}

class AndroidSamplePool(private val assets: AssetManager) : SamplePool {
    private val pool = SoundPool.Builder()
        .setMaxStreams(MAX_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    override fun load(sound: UiSound): Int? = try {
        assets.openFd(sound.assetPath).use { pool.load(it, NORMAL_PRIORITY) }
    } catch (_: IOException) {
        null
    }

    override fun play(id: Int, gain: Float) {
        pool.play(id, gain, gain, NORMAL_PRIORITY, NO_LOOP, NORMAL_RATE)
    }

    override fun setOnLoaded(listener: (id: Int, ok: Boolean) -> Unit) {
        pool.setOnLoadCompleteListener { _, id, status -> listener(id, status == 0) }
    }
}
