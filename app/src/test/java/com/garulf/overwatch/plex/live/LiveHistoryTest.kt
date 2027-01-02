package com.garulf.overwatch.plex.live

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.profile.ProfileId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LiveHistoryTest {
    private val store = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("live_history_test", Context.MODE_PRIVATE)
    private val me = ProfileId("owner")
    private val kid = ProfileId("kid")

    @Test
    fun theLastChannelsAreKeptNewestFirstWithoutRepeats() {
        val history = LiveHistory(store, me)
        (1..9).forEach { history.watched("FREE:$it") }
        history.watched("FREE:5")
        val expected = listOf(5, 9, 8, 7, 6, 4, 3, 2).map { "FREE:$it" }
        assertEquals(expected, history.ids.value)
        assertEquals(expected, LiveHistory(store, me).ids.value)
    }

    @Test
    fun forgettingOnePersonLeavesTheOthers() {
        val history = LiveHistory(store, kid).apply { watched("FREE:1") }
        LiveHistory(store, me).watched("FREE:2")
        history.forget()
        assertTrue(history.ids.value.isEmpty())
        assertTrue(LiveHistory(store, kid).ids.value.isEmpty())
        assertEquals(listOf("FREE:2"), LiveHistory(store, me).ids.value)
    }

    @Test
    fun forgottenFavoritesAreGoneForEveryoneLooking() {
        val favorites = LiveFavorites(store, kid).apply { toggle("FREE:1") }
        favorites.forget()
        assertTrue(favorites.ids.value.isEmpty())
        assertTrue(LiveFavorites(store, kid).ids.value.isEmpty())
    }
}
