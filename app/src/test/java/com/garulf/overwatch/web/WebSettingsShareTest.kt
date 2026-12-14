package com.garulf.overwatch.web

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WebSettingsShareTest {
    @Test
    fun stateAfterIdleIsFresh() = runTest {
        val upstream = MutableStateFlow(1)
        val shared = upstream.sharedForWeb(backgroundScope)
        assertEquals(1, shared.first())
        advanceTimeBy(6_000)
        upstream.value = 2
        assertEquals(2, shared.first())
    }
}
