package com.garulf.overwatch.games

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GameListsTest {
    @get:Rule val folder = TemporaryFolder()
    private val data by lazy { PreferenceDataStoreFactory.create { File(folder.root, "library.preferences_pb") } }
    private val kid = ProfileId("kid")

    @Test
    fun listsAreIndependentAcrossGamesProfilesAndArtwork() = runBlocking {
        val store = GameListsStore(data)
        val art = ArtworkStore(data)
        val image = "https://cdn2.steamgriddb.com/grid/cover.png"
        art.set(kid, "steam:1", GridKind.COVER, image)
        store.favorite(kid, "app:local", true)
        store.favorite(kid, "steam:1", true)
        store.favorite(kid, "steam:1", true)
        store.hide(kid, "steam:1", true)
        store.hide(OWNER_PROFILE, "hostapp:doom", true)
        val reopened = GameListsStore(data)
        assertEquals(GameLists(setOf("app:local", "steam:1"), setOf("steam:1")), reopened.observe(kid).first())
        reopened.favorite(kid, "app:local", false)
        reopened.hide(kid, "steam:1", false)
        assertEquals(GameLists(setOf("steam:1")), store.observe(kid).first())
        reopened.hide(kid, "hostapp:doom", true)
        reopened.forget(kid)
        assertEquals(GameLists(), store.observe(kid).first())
        assertEquals(GameLists(hidden = setOf("hostapp:doom")), store.observe(OWNER_PROFILE).first())
        assertEquals(image, art.observe(kid).first()["steam:1"]?.get(GridKind.COVER))
    }

    @Test
    fun hidingAndroidGamesUsesTheAppPreferences() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { GameListsStore(data).hide(kid, "app:local", true) }
        }
    }
}
