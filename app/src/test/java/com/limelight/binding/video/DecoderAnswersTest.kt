package com.limelight.binding.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DecoderAnswersTest {
    private val asked = mutableListOf<String>()
    private val answers = DecoderAnswers()

    @Test
    fun `asks each decoder once`() {
        repeat(2) { assertTrue(ask("c2.example.hevc", true)) }
        repeat(2) { assertFalse(ask("c2.example.avc", false)) }
        assertEquals(listOf("c2.example.hevc", "c2.example.avc"), asked)
    }

    @Test
    fun `asks again when a decoder could not answer`() {
        assertFalse(ask("c2.example.hevc", null))
        assertTrue(ask("c2.example.hevc", true))
    }

    private fun ask(decoder: String, answer: Boolean?) = answers.ask(decoder) {
        asked += it
        answer
    }
}
