package com.garulf.overwatch.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FlatCrossfadeTest {
    @Test
    fun settledTransitionShowsOnlyTheTarget() {
        assertEquals(listOf("b"), crossfadeStates(listOf("a", "b"), current = "b", target = "b"))
    }

    @Test
    fun runningTransitionDrawsTheTargetOverTheOutgoingState() {
        assertEquals(listOf("a", "b"), crossfadeStates(listOf("a"), current = "a", target = "b"))
    }

    @Test
    fun interruptedTransitionKeepsFadingStatesUntilItSettles() {
        assertEquals(listOf("a", "b", "c"), crossfadeStates(listOf("a", "b"), current = "a", target = "c"))
    }

    @Test
    fun returningToAShownStateDoesNotDuplicateIt() {
        assertEquals(listOf("a", "b"), crossfadeStates(listOf("a", "b"), current = "b", target = "a"))
    }
}
