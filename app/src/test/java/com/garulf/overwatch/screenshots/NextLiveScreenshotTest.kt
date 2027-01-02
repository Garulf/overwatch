package com.garulf.overwatch.screenshots

import android.app.Application
import android.content.Context
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.next.live.LivePlayerScreen
import com.garulf.overwatch.next.live.NextLiveScreen
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.nextRailTag
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexPerson
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.live.FakeLiveSource
import com.garulf.overwatch.plex.live.HALF_HOUR_MS
import com.garulf.overwatch.plex.live.LiveCategory
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveFavorites
import com.garulf.overwatch.plex.live.LiveGuide
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.LiveOrigin
import com.garulf.overwatch.plex.live.LiveViewModel
import com.garulf.overwatch.plex.live.Programme
import com.garulf.overwatch.plex.live.guideStart
import com.garulf.overwatch.plex.live.player.ALL_CHANNELS
import com.garulf.overwatch.plex.live.player.LiveList
import com.garulf.overwatch.plex.live.player.LivePreview
import com.garulf.overwatch.plex.live.player.LiveSession
import com.garulf.overwatch.plex.live.player.LiveTurn
import com.garulf.overwatch.power.PowerController
import com.garulf.overwatch.power.SleepTimer
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextLiveScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val start = guideStart(System.currentTimeMillis())
    private val palette = listOf(0xFF4FB8D8, 0xFF8A6A3C, 0xFF2E6E5A, 0xFFC9A227, 0xFF7A3C4F, 0xFF3C4F7A, 0xFF5C4A8C, 0xFF6B5A44).map { it.toInt() }
    private val names = listOf(
        "Test News", "Retro Movies", "Cooking All Day", "Mystery Hour", "Space and Science", "Classic Comedy", "Nature Live", "Kids Corner",
        "World Football", "Game Shows", "Westerns", "Quiet Piano",
    )
    private val channels = names.mapIndexed { i, name -> LiveChannel(LiveOrigin.FREE, "$i", "/$i.m3u8", name, number = "${101 + i}".takeIf { i % 4 != 3 }, logo = logo(i)) }
    private val source = FakeLiveSource(
        lineup = channels,
        schedule = channels.dropLast(1).withIndex().associate { (i, channel) -> channel.id to day(i) },
    ).apply {
        genres = listOf("News", "Movies", "Crime", "Comedy", "Sports", "Food and Home", "Nature", "Kids", "Music").map { LiveCategory(it, it) }
        channelsIn = { category -> channels.drop(genres.indexOf(category)).take(4) }
    }
    private val art = FakeArtBook(
        covers = channels.indices.associate { picture(it) to FakeArt(palette[it % palette.size], names[it].uppercase()) } +
            channels.indices.associate { logo(it) to logoArt(it) },
    )
    private val loader = fakeImageLoader(ApplicationProvider.getApplicationContext(), art)
    private var model: LiveViewModel? = null
    private var session: LiveSession? = null

    @After
    fun close() = compose.runOnUiThread {
        model?.viewModelScope?.cancel()
        session?.close() ?: Unit
    }

    @Test
    fun onNow() {
        page()
        compose.onNodeWithTag(nextRailTag("browse")).requestFocus()
        settle()
        listOf(Key.DirectionCenter, Key.DirectionDown, Key.DirectionCenter).forEach(::press)
        modes.capture("next-live-on-now")
    }

    @Test
    fun guide() {
        page()
        listOf(Key.DirectionDown, Key.DirectionDown).forEach(::press)
        modes.capture("next-live-guide")
        press(Key.DirectionRight)
        modes.capture("next-live-guide-details")
    }

    @Test
    fun watching() {
        player(channels[1])
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/next-live-strip.png")
        repeat(3) { watch(Key.DirectionDown) }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/next-live-channels.png")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.mainClock.advanceTimeBy(80)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/next-live-channels-moving.png")
        watch(Key.DirectionRight)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/next-live-channels-favorites.png")
        repeat(6) { watch(Key.DirectionRight) }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/next-live-channels-category.png")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        watch(Key.DirectionCenter)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/next-live-controls.png")
        watch(Key.DirectionDown)
        settle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/next-live-info.png")
        watch(Key.DirectionDown)
        settle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/next-live-info-others.png")
    }

    @Test
    fun upNext() {
        player(channels[2], clock = { day(2)[1].startMs - 42_000 })
        compose.mainClock.advanceTimeBy(5_000)
        repeat(8) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(100)
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/next-live-up-next.png")
    }

    @Test
    fun reconnecting() {
        player(channels[2])
        compose.runOnUiThread {
            session!!.dial.played()
            session!!.dial.recover("It broke.")
        }
        repeat(3) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(100)
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/next-live-reconnecting.png")
    }

    private fun player(channel: LiveChannel, clock: () -> Long = System::currentTimeMillis) {
        leaveTouchMode()
        compose.runOnUiThread {
            val activity = compose.activity
            val timer = SleepTimer(activity.lifecycleScope, MutableStateFlow(OWNER_PROFILE), PowerController({ true }, {}))
            session = LiveSession(
                activity, LiveTurn(OWNER_PROFILE, LiveList(ALL_CHANNELS, channels), channel), LiveGuide(listOf(source)),
                activity.lifecycleScope, LiveReleases(activity.lifecycleScope), timer,
                favorites = setOf(channels[2].id, channels[6].id), exit = {},
            ).also { it.start() }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            OverwatchTheme {
                modes.Page { WithInterfaceStyle(InterfaceStyle.NEXT) { LivePlayerScreen(session!!, loader, clock = clock, exit = {}) } }
            }
        }
        repeat(3) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(100)
        }
    }

    private fun watch(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        repeat(8) {
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(100)
        }
    }

    private fun page() {
        leaveTouchMode()
        val store = compose.activity.getSharedPreferences("live_pictures", Context.MODE_PRIVATE)
        val live = LiveViewModel(LiveGuide(listOf(source)), LiveFavorites(store, OWNER_PROFILE), MutableStateFlow(true))
        model = live
        val scenes = NextSceneLoader(ApplicationProvider.getApplicationContext(), loader, worker = Dispatchers.Unconfined)
        compose.setContent {
            val scope = rememberCoroutineScope()
            val preview = remember { LivePreview(compose.activity, OWNER_PROFILE, scope, LiveReleases(scope), source::tune) }
            OverwatchTheme {
                modes.Page {
                    NextLiveScreen(live, loader, SectionShell(overlayOpen = false, onEvent = {}, scenes), onWatch = { _, _ -> }, preview = preview)
                }
            }
        }
        settle()
    }

    private fun day(channel: Int): List<Programme> {
        val length = (2 + channel % 3) * HALF_HOUR_MS
        return (0 until 12).map { i ->
            val from = start + i * length
            Programme(
                title = "Part ${i + 1}", show = "${names[channel]} ${i + 1}",
                summary = "An evening with ${names[channel]}. The programme looks back at the week, meets three guests and ends with " +
                    "a long walk along the coast. It was first shown last spring and has been on every month since then.",
                startMs = from, endMs = from + length, picture = picture(channel).takeIf { channel != 1 },
                kind = PlexKind.EPISODE,
                rich = PlexRichDetail(
                    contentRating = "TV-PG", releaseDate = "2019-05-03", genres = listOf("Talk", "Travel"),
                    cast = listOf("Ada Vale", "Jonas Reed", "Mira Holt").map { PlexPerson(null, it, "Guest", null) },
                ),
            )
        }
    }

    private fun logoArt(channel: Int) = when (channel % 4) {
        1 -> FakeArt(0, names[channel].substringBefore(' '), ink = 0xFF101014.toInt())
        3 -> FakeArt(palette[channel % palette.size], names[channel].take(1))
        else -> FakeArt(0, names[channel].substringBefore(' '))
    }

    private fun logo(channel: Int) = "https://example.test/logo-$channel.png"

    private fun picture(channel: Int) = "https://example.test/$channel.jpg"

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }

    private val modes = BothModes(settle = ::settle) { name ->
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }
}
