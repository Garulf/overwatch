package com.garulf.overwatch.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CapsuleFocusTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var state: CapsuleFocusState
    private var focused by mutableStateOf(false)

    private fun render(lowEffects: Boolean) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLowEffects provides lowEffects) {
                state = rememberCapsuleFocus(focused)
                Box(Modifier.size(100.dp).capsuleScale(state).capsuleDecor(state, focused))
            }
        }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { focused = true }
    }

    private fun advance(ms: Long) {
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    @Test
    fun fullEffectsSweepTheShineFadeInTheGlowAndPulseTheOutline() {
        render(lowEffects = false)
        advance(500)
        assertTrue("shine is sweeping", state.shineAlpha > 0f)
        advance(500)
        assertEquals(1f, state.glowAlpha, 0.001f)
        assertEquals(1.053f, state.currentScale, 0.001f)
        assertEquals(1f, state.outlineProgress, 0.001f)
        assertTrue("focused outline stays visible through the pulse", state.outlineAlpha in 0.7f..0.78f)
        advance(600)
        assertTrue("outline brightens again", state.outlineAlpha > 0.9f)
    }

    @Test
    fun lowEffectsSkipsPulseShineAndGlow() {
        render(lowEffects = true)
        listOf(100L, 400L, 500L, 500L, 600L).forEach { step ->
            advance(step)
            assertEquals(1f, state.outlineProgress, 0.001f)
            assertEquals(0f, state.shineAlpha, 0.001f)
            assertEquals(0f, state.glowAlpha, 0.001f)
        }
        assertEquals(1.053f, state.currentScale, 0.001f)
        assertEquals(CAPSULE_OUTLINE_ALPHA, state.outlineAlpha, 0.001f)
    }

    @Test
    fun losingFocusDropsTheExtrasAndScalesBack() {
        render(lowEffects = false)
        advance(800)
        compose.runOnIdle { focused = false }
        advance(200)
        assertEquals(1f, state.currentScale, 0.001f)
        assertEquals(0f, state.glowAlpha, 0.001f)
        assertEquals(0f, state.shineAlpha, 0.001f)
    }
}
