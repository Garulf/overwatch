package com.garulf.overwatch.games

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArtworkStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val data by lazy { PreferenceDataStoreFactory.create { File(folder.root, "artwork.preferences_pb") } }
    private val cover = "https://cdn2.steamgriddb.com/grid/cover.png"
    private val wide = "https://cdn2.steamgriddb.com/grid/wide.png"

    @Test
    fun choicesSurviveReopeningAndResetIndependentlyByProfileItemAndSlot() = runBlocking {
        val kid = ProfileId("kid")
        val store = ArtworkStore(data)
        store.set(kid, "hostapp:pc:1", GridKind.COVER, cover)
        store.set(kid, "hostapp:pc:1", GridKind.HEADER, wide)
        store.set(kid, "app:game", GridKind.COVER, cover)
        store.set(OWNER_PROFILE, "hostapp:pc:1", GridKind.HEADER, cover)
        val reopened = ArtworkStore(data)
        assertEquals(mapOf(GridKind.COVER to cover, GridKind.HEADER to wide), reopened.observe(kid).first()["hostapp:pc:1"])
        reopened.set(kid, "hostapp:pc:1", GridKind.COVER, null)
        val current = reopened.observe(kid).first()
        assertEquals(mapOf(GridKind.HEADER to wide), current["hostapp:pc:1"])
        assertEquals(mapOf(GridKind.COVER to cover), current["app:game"])
        reopened.forget(kid)
        assertTrue(store.observe(kid).first().isEmpty())
        assertEquals(mapOf(GridKind.HEADER to cover), store.observe(OWNER_PROFILE).first()["hostapp:pc:1"])
    }

    @Test
    fun onlyPublicSteamGridDbUrlsCanBeSaved() {
        val store = ArtworkStore(data)
        for (url in listOf("https://example.org/a.png", "$cover?key=secret", "file:///a.png")) {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { store.set(OWNER_PROFILE, "app:game", GridKind.COVER, url) }
            }
        }
    }
}
