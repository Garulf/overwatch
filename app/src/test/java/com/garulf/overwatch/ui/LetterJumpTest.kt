package com.garulf.overwatch.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LetterJumpTest {
    @Test fun groupsNumbersAndPunctuationAndIgnoresCase() {
        assertEquals(listOf(0, 3, 5), letterStarts(listOf("", "!", "42", " apple", "Art", "Bear")))
    }
}
