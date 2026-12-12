package com.garulf.overwatch.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TabContentTest {
    @get:Rule val compose = createComposeRule()

    private data class Page(val tab: Int, val rows: List<String>)

    @Test
    fun onlyTheTabBeingShownIsActiveWhileTheOutgoingOneLeaves() {
        var page by mutableStateOf(Page(0, listOf("a")))
        val activeByTab = mutableMapOf<Int, Boolean>()
        compose.setContent {
            TabContent(state = page, key = { it.tab }, order = { it }) { shown, active -> activeByTab[shown.tab] = active }
        }
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            page = Page(1, listOf("b"))
            Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeBy(40)

        assertEquals(mapOf(0 to false, 1 to true), activeByTab)
    }

    @Test
    fun aNewListForTheSameTabKeepsItActive() {
        var page by mutableStateOf(Page(0, listOf("a")))
        val activeByTab = mutableMapOf<Int, Boolean>()
        compose.setContent {
            TabContent(state = page, key = { it.tab }, order = { it }) { shown, active -> activeByTab[shown.tab] = active }
        }
        page = Page(0, listOf("a", "b"))
        compose.waitForIdle()

        assertEquals(mapOf(0 to true), activeByTab)
    }
}
