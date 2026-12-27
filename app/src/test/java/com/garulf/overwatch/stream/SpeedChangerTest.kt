package com.garulf.overwatch.stream

import com.limelight.binding.audio.SpeedChanger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin

private const val RATE = 48_000.0
private const val PACKET = 240
private const val LOUD = 20_000.0

class SpeedChangerTest {
    /** Plays packets of sines, one frequency per channel, and returns what comes out of each channel. */
    private fun play(frequencies: List<Double>, packets: Int, faster: (packet: Int) -> Boolean): List<List<Short>> {
        val changer = SpeedChanger(frequencies.size, PACKET)
        val out = List(frequencies.size) { mutableListOf<Short>() }
        repeat(packets) { packet ->
            val samples = ShortArray(PACKET * frequencies.size) { i ->
                val frame = packet * PACKET + i / frequencies.size
                sine(frequencies[i % frequencies.size], frame)
            }
            val count = changer.play(samples, faster(packet))
            assertEquals(0, count % frequencies.size)
            for (i in 0 until count) out[i % frequencies.size] += changer.output()[i]
        }
        return out
    }

    private fun sine(frequency: Double, frame: Int) = (LOUD * sin(2 * PI * frequency * frame / RATE)).roundToInt().toShort()

    /** How far what is left after taking out the expected sine lies below it, in dB. */
    private fun cleanness(sound: List<Short>, frequency: Double): Double {
        val step = 2 * PI * frequency / RATE
        val ss = sound.indices.sumOf { sin(step * it) * sin(step * it) }
        val cc = sound.indices.sumOf { cos(step * it) * cos(step * it) }
        val sc = sound.indices.sumOf { sin(step * it) * cos(step * it) }
        val s = sound.indices.sumOf { sound[it] * sin(step * it) }
        val c = sound.indices.sumOf { sound[it] * cos(step * it) }
        val a = (s * cc - c * sc) / (ss * cc - sc * sc)
        val b = (c * ss - s * sc) / (ss * cc - sc * sc)
        val rest = sound.indices.sumOf { (sound[it] - a * sin(step * it) - b * cos(step * it)).let { d -> d * d } } / sound.size
        return 10 * log10((a * a + b * b) / 2 / rest)
    }

    @Test
    fun `sound at normal speed is not touched`() {
        val out = play(listOf(997.0), packets = 20) { false }.single()
        assertArrayEquals(ShortArray(out.size) { sine(997.0, it) }, out.toShortArray())
        assertTrue("${20 * PACKET - out.size} frames held back", 20 * PACKET - out.size <= 8)
    }

    @Test
    fun `faster sound takes less time`() {
        val out = play(listOf(997.0), packets = 1000) { true }.single()
        assertEquals(1000 * PACKET / SpeedChanger.FASTER, out.size.toDouble(), 40.0)
    }

    @Test
    fun `every channel stays clean while it plays faster`() {
        val frequencies = listOf(60.0, 440.0, 1000.0, 3000.0, 5000.0, 8000.0, 10_000.0, 12_000.0)
        val out = play(frequencies, packets = 220) { true }
        frequencies.forEachIndexed { channel, frequency ->
            val steady = out[channel].drop(20 * PACKET).take(40_000)
            val db = cleanness(steady, frequency * SpeedChanger.FASTER)
            assertTrue("$frequency Hz: $db dB", db > 60)
        }
    }

    @Test
    fun `changing speed does not click`() {
        val frequency = 440.0
        val out = play(listOf(frequency), packets = 400) { it / 50 % 2 == 1 }.single()
        val step = 2 * PI * frequency / RATE
        val steepest = LOUD * step * SpeedChanger.FASTER
        val sharpestBend = steepest * step * SpeedChanger.FASTER
        assertTrue(out.zipWithNext().all { (a, b) -> abs(b - a) <= steepest + 2 })
        assertTrue(out.windowed(3).all { (a, b, c) -> abs(a - 2 * b + c) <= sharpestBend + 3 })
    }

    @Test
    fun `sound is untouched again after catching up`() {
        val out = play(listOf(997.0), packets = 300) { it < 100 }.single()
        val tail = out.takeLast(50 * PACKET)
        val offset = (0 until 300 * PACKET - tail.size + 1).last { start -> tail.indices.all { tail[it] == sine(997.0, start + it) } }
        assertTrue(300 * PACKET - (offset + tail.size) <= 8)
    }

    /** Faster sound gets this close to a whole sample about once in ten minutes, too rarely to wait for in a test. */
    @Test
    fun `reading just before a whole sample stays within the kernel`() {
        val changer = SpeedChanger(1, PACKET)
        val steady = ShortArray(PACKET) { 1000 }
        changer.play(steady, true)
        SpeedChanger::class.java.getDeclaredField("offset").apply { isAccessible = true }.setDouble(changer, Math.nextDown(1.0))
        assertTrue(changer.play(steady, true) > 0)
        assertEquals(1000, changer.output()[0].toInt())
    }

    @Test
    fun `the loudest sound does not wrap around`() {
        val changer = SpeedChanger(1, PACKET)
        repeat(200) { packet ->
            val square = ShortArray(PACKET) { if ((packet * PACKET + it) / 50 % 2 == 0) Short.MAX_VALUE else Short.MIN_VALUE }
            val count = changer.play(square, true)
            val out = changer.output().take(count)
            assertTrue(out.windowed(25).none { near -> near.count { it > 20_000 } in 1..3 && near.first() < -20_000 && near.last() < -20_000 })
        }
    }
}
