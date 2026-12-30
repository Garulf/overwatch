package com.garulf.overwatch.next.music

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import com.garulf.overwatch.music.FakeMusicLibrary
import com.garulf.overwatch.music.MusicFailure
import com.garulf.overwatch.music.MusicItem
import com.garulf.overwatch.music.MusicKind
import com.garulf.overwatch.music.MusicPlay
import com.garulf.overwatch.music.MusicPlayer
import com.garulf.overwatch.music.MusicSession
import com.garulf.overwatch.music.MusicShelf
import com.garulf.overwatch.music.MusicStarter
import com.garulf.overwatch.music.MusicViewModel
import com.garulf.overwatch.music.musicItem
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.section.sectionCardTag
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.nextRailTag
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextMusicScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val first = musicItem(MusicKind.ALBUM, "a1", "First", "Band")
    private val second = musicItem(MusicKind.ALBUM, "a2", "Second", "Band")
    private val songs = (1..3).map { musicItem(MusicKind.SONG, "s$it", "Song $it", "Band", number = it) }
    private val band = musicItem(MusicKind.ARTIST, "b", "Band")
    private val library = FakeMusicLibrary(
        mapOf(
            MusicShelf.ALBUMS.name to listOf(first, second),
            MusicShelf.ARTISTS.name to listOf(band),
            MusicShelf.SONGS.name to songs,
            second.uri to songs,
            band.uri to listOf(first),
        ),
    )
    private val session = MutableStateFlow<MusicSession?>(MusicSession(library, "http://10.0.0.5:8095/", "tv", openApp = false))
    private var model: MusicViewModel? = null

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @After
    fun clear() = compose.runOnUiThread { model?.viewModelScope?.cancel() ?: Unit }

    @Test
    fun anAlbumOpensAndBackReturnsToIt() {
        show()
        card(first).assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        card(songs[0]).assertIsFocused()
        compose.onNodeWithText("3 songs").assertExists()
        back()
        card(second).assertIsFocused()
    }

    @Test
    fun aSongPlaysItsAlbumFromThere() {
        show()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("tv" to MusicPlay(listOf(second.uri), start = songs[1].uri)), library.played.toList())
        compose.onNodeWithText("Playing on Den TV").assertExists()
        card(songs[1]).assertIsFocused()
    }

    @Test
    fun theSongsShelfKeepsPlayingWhatFollows() {
        show()
        choose("browse", steps = 3)
        card(songs[0]).assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(MusicPlay(songs.drop(1).map { it.uri }), library.played.single().second)
    }

    @Test
    fun shuffleIsOnlyOfferedInsideSomething() {
        show()
        rail("shuffle").assertDoesNotExist()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        rail("sort").assertDoesNotExist()
        rail("shuffle").requestFocus()
        settle()
        press(Key.DirectionCenter)
        assertEquals(MusicPlay(listOf(second.uri), shuffle = true), library.played.single().second)
        card(songs[0]).assertIsFocused()
    }

    @Test
    fun theFirstPlayAsksWhichPlayerAndThenPlays() {
        library.found = listOf(MusicPlayer("k", "Kitchen", true), MusicPlayer("tv", "Den TV", true))
        session.value = session.value!!.copy(player = null)
        show()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        press(Key.DirectionCenter)
        assertEquals(0, library.played.size)
        compose.onNodeWithText("Kitchen").assertExists()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("tv" to MusicPlay(listOf(second.uri), start = songs[0].uri)), library.played.toList())
        card(songs[0]).assertIsFocused()
    }

    @Test
    fun aFailureLeavesTheRailInReach() {
        library.failure = MusicFailure("Could not reach it.")
        show()
        compose.onNodeWithText("Could not reach it.").assertExists()
        press(Key.DirectionLeft)
        rail("MUSIC").assertIsFocused()
    }

    private fun show() {
        val images = ImageLoader.Builder(compose.activity).build()
        val scenes = NextSceneLoader(compose.activity, images, worker = Dispatchers.Unconfined)
        val music = MusicViewModel(
            session,
            MusicStarter({ true }),
            savePlayer = { id -> session.value = session.value!!.copy(player = id); null },
            saveOpenApp = { null },
        )
        model = music
        compose.setContent {
            OverwatchTheme { NextMusicScreen(music, images, SectionShell(overlayOpen = false, onEvent = {}, scenes), canOpenApp = true) }
        }
        settle()
    }

    private fun card(item: MusicItem) = compose.onNodeWithTag(sectionCardTag(item.uri))

    private fun rail(key: String) = compose.onNodeWithTag(nextRailTag(key))

    private fun choose(row: String, steps: Int) {
        rail(row).requestFocus()
        settle()
        press(Key.DirectionCenter)
        repeat(steps) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() = repeat(4) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }
}
