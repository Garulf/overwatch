package com.garulf.overwatch.baselineprofile

import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

private const val DEFAULT_PACKAGE = "com.garulf.overwatch"
private const val MAIN_ACTIVITY = "com.garulf.overwatch.MainActivity"
private const val UI_TIMEOUT_MS = 10_000L
private const val SETTLE_MS = 600L
private const val REPEAT_INTERVAL_MS = 80L
internal const val NAVIGATION_STEPS = 8

private const val MENU_ITEMS_ABOVE_GAMES = 1
private const val MENU_ITEMS_ABOVE_MOVIES = 2
private const val MENU_ITEMS_ABOVE_TV_SHOWS = 3
private const val MENU_ITEMS_ABOVE_APPS = 5
private const val MENU_ITEMS_ABOVE_SETTINGS = 7

private const val SHELF_STEPS = 15
private const val GRID_STEPS = 10
private const val BAND_CARD_STEPS = 6
private const val EPISODE_STEPS = 10
private const val SHOW_PAGE_ROWS_ABOVE_EPISODES = 2
private const val PLAY_BUTTON_HINT = "in the Plex app"

val targetPackage: String
    get() = InstrumentationRegistry.getArguments().getString("targetAppId") ?: DEFAULT_PACKAGE

fun MacrobenchmarkScope.startOverwatch(returnHome: Boolean = false) {
    val intent = Intent(Intent.ACTION_MAIN).apply {
        component = ComponentName(targetPackage, MAIN_ACTIVITY)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (returnHome) addCategory(Intent.CATEGORY_HOME) else addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
    startActivityAndWait(intent)
}

fun MacrobenchmarkScope.waitForHomeShelf(index: Int? = null) {
    val tag = Pattern.compile("home_shelf_" + (index?.toString() ?: "[0-9]+"))
    val tile = By.pkg(targetPackage).res(tag).focused(true).enabled(true).clickable(true)
    check(device.wait(Until.hasObject(tile), UI_TIMEOUT_MS) && device.currentPackageName == targetPackage) {
        "Expected a focused Recent tile ($tag) in $targetPackage. Use a populated profile without a picker or dialogs."
    }
}

internal fun MacrobenchmarkScope.launchExternalApp() {
    val context = InstrumentationRegistry.getInstrumentation().context
    val app = InstrumentationRegistry.getArguments().getString("returnAppPackage")
    val intent = if (app == null) Intent(Settings.ACTION_SETTINGS) else {
        checkNotNull(context.packageManager.getLeanbackLaunchIntentForPackage(app)) { "No TV activity for $app" }
    }
    val activity = checkNotNull(intent.resolveActivity(context.packageManager)) { "No external activity for $intent" }
    val external = activity.packageName
    check(external != targetPackage)
    context.startActivity(intent.setComponent(activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    val foreground = device.wait(Until.hasObject(By.pkg(external).depth(0)), UI_TIMEOUT_MS)
    check(foreground && device.currentPackageName == external && !device.hasObject(By.pkg(targetPackage).focused(true))) {
        "Expected $external to take the foreground before returning Home"
    }
}

internal fun MacrobenchmarkScope.launcherPid(): Int {
    require(targetPackage.matches(Regex("[a-zA-Z0-9_.]+")))
    return checkNotNull(device.executeShellCommand("pidof $targetPackage").trim().toIntOrNull()) {
        "Expected one running launcher process for $targetPackage"
    }
}

// UiDevice.pressKeyCode waits for idle before every event, which serializes the shelf animations.
internal fun rapidDpad(key: Int) {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    repeat(NAVIGATION_STEPS) { step ->
        if (step > 0) SystemClock.sleep(REPEAT_INTERVAL_MS)
        val time = SystemClock.uptimeMillis()
        val down = KeyEvent(
            time, time, KeyEvent.ACTION_DOWN, key, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD,
            0, 0, InputDevice.SOURCE_DPAD,
        )
        check(automation.injectInputEvent(down, false)) { "D-pad down failed at step $step" }
        check(automation.injectInputEvent(KeyEvent.changeAction(down, KeyEvent.ACTION_UP), false)) {
            "D-pad up failed at step $step"
        }
    }
}

fun MacrobenchmarkScope.press(keyCode: Int, times: Int = 1) {
    repeat(times) {
        device.pressKeyCode(keyCode)
        device.waitForIdle()
    }
    Thread.sleep(SETTLE_MS)
}

/** Detail pages open with focus on Play, which hands off to Plex. The journeys must never get there. */
fun MacrobenchmarkScope.checkStillInFront() {
    if (device.currentPackageName == targetPackage) return
    device.pressBack()
    error("Left $targetPackage for ${device.currentPackageName}")
}

fun MacrobenchmarkScope.scrollShelf() {
    press(KeyEvent.KEYCODE_DPAD_RIGHT, times = SHELF_STEPS)
    press(KeyEvent.KEYCODE_DPAD_LEFT, times = SHELF_STEPS)
}

fun MacrobenchmarkScope.browseBand() {
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    press(KeyEvent.KEYCODE_DPAD_RIGHT)
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    press(KeyEvent.KEYCODE_DPAD_RIGHT, times = BAND_CARD_STEPS)
    press(KeyEvent.KEYCODE_DPAD_LEFT, times = BAND_CARD_STEPS)
    press(KeyEvent.KEYCODE_BACK)
    checkStillInFront()
}

fun MacrobenchmarkScope.openAndCloseSideMenu() {
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    check(device.wait(Until.hasObject(By.text("Settings")), UI_TIMEOUT_MS)) { "Side menu did not open" }
    press(KeyEvent.KEYCODE_BACK)
}

private fun MacrobenchmarkScope.enterSectionFromMenu(label: String, itemsAboveIt: Int) {
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    check(device.wait(Until.hasObject(By.text(label)), UI_TIMEOUT_MS)) { "Side menu did not open" }
    press(KeyEvent.KEYCODE_DPAD_DOWN, times = itemsAboveIt)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    checkStillInFront()
}

private fun MacrobenchmarkScope.backToHome() {
    press(KeyEvent.KEYCODE_BACK)
    waitForHomeShelf()
    checkStillInFront()
}

fun MacrobenchmarkScope.openSectionFromMenu(label: String, itemsAboveIt: Int) {
    enterSectionFromMenu(label, itemsAboveIt)
    backToHome()
}

private fun MacrobenchmarkScope.waitForLibraryFocus(title: String) {
    check(device.wait(Until.hasObject(By.text(title)), UI_TIMEOUT_MS)) { "$title did not open" }
    check(device.wait(Until.hasObject(By.pkg(targetPackage).focused(true)), UI_TIMEOUT_MS)) { "$title never took focus" }
}

private fun MacrobenchmarkScope.openFocusedPosterAndLeave(afterOpening: () -> Unit = {}) {
    press(KeyEvent.KEYCODE_DPAD_DOWN)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    check(device.wait(Until.hasObject(By.textContains(PLAY_BUTTON_HINT)), UI_TIMEOUT_MS)) { "Details page did not open" }
    checkStillInFront()
    afterOpening()
    press(KeyEvent.KEYCODE_BACK)
    checkStillInFront()
}

fun MacrobenchmarkScope.browseMovies() {
    enterSectionFromMenu("Movies", MENU_ITEMS_ABOVE_MOVIES)
    waitForLibraryFocus("Movies")
    press(KeyEvent.KEYCODE_DPAD_DOWN, times = GRID_STEPS)
    press(KeyEvent.KEYCODE_DPAD_UP, times = GRID_STEPS)
    openFocusedPosterAndLeave()
    backToHome()
}

fun MacrobenchmarkScope.browseTvShows() {
    enterSectionFromMenu("TV Shows", MENU_ITEMS_ABOVE_TV_SHOWS)
    waitForLibraryFocus("TV Shows")
    press(KeyEvent.KEYCODE_DPAD_DOWN, times = 2)
    openFocusedPosterAndLeave {
        press(KeyEvent.KEYCODE_DPAD_DOWN, times = SHOW_PAGE_ROWS_ABOVE_EPISODES)
        press(KeyEvent.KEYCODE_DPAD_RIGHT, times = EPISODE_STEPS)
        press(KeyEvent.KEYCODE_DPAD_LEFT, times = EPISODE_STEPS)
    }
    backToHome()
}

fun MacrobenchmarkScope.openGames() = openSectionFromMenu("Games", MENU_ITEMS_ABOVE_GAMES)

fun MacrobenchmarkScope.openApps() = openSectionFromMenu("Apps", MENU_ITEMS_ABOVE_APPS)

fun MacrobenchmarkScope.openSettings() = openSectionFromMenu("Settings", MENU_ITEMS_ABOVE_SETTINGS)
