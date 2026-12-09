package com.garulf.overwatch.baselineprofile

import android.content.ComponentName
import android.content.Intent
import android.view.KeyEvent
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until

private const val DEFAULT_PACKAGE = "com.garulf.overwatch"
private const val MAIN_ACTIVITY = "com.garulf.overwatch.MainActivity"
private const val UI_TIMEOUT_MS = 10_000L
private const val SETTLE_MS = 600L

private const val MENU_ITEMS_ABOVE_APPS = 5
private const val MENU_ITEMS_ABOVE_SETTINGS = 7

val targetPackage: String
    get() = InstrumentationRegistry.getArguments().getString("targetAppId") ?: DEFAULT_PACKAGE

fun MacrobenchmarkScope.startOverwatch() {
    val intent = Intent(Intent.ACTION_MAIN).apply {
        component = ComponentName(targetPackage, MAIN_ACTIVITY)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
    startActivityAndWait(intent)
}

fun MacrobenchmarkScope.waitForHomeShelf() {
    val shelfHasFocus = device.wait(Until.hasObject(By.pkg(targetPackage).focused(true)), UI_TIMEOUT_MS)
    check(shelfHasFocus) { "Home shelf never took focus in $targetPackage" }
}

fun MacrobenchmarkScope.press(keyCode: Int, times: Int = 1) {
    repeat(times) {
        device.pressKeyCode(keyCode)
        device.waitForIdle()
    }
    Thread.sleep(SETTLE_MS)
}

fun MacrobenchmarkScope.scrollShelf() {
    press(KeyEvent.KEYCODE_DPAD_RIGHT, times = 6)
    press(KeyEvent.KEYCODE_DPAD_LEFT, times = 6)
}

fun MacrobenchmarkScope.openAndCloseSideMenu() {
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    check(device.wait(Until.hasObject(By.text("Settings")), UI_TIMEOUT_MS)) { "Side menu did not open" }
    press(KeyEvent.KEYCODE_BACK)
}

fun MacrobenchmarkScope.openSectionFromMenu(label: String, itemsAboveIt: Int) {
    press(KeyEvent.KEYCODE_DPAD_LEFT)
    check(device.wait(Until.hasObject(By.text(label)), UI_TIMEOUT_MS)) { "Side menu did not open" }
    press(KeyEvent.KEYCODE_DPAD_DOWN, times = itemsAboveIt)
    press(KeyEvent.KEYCODE_DPAD_CENTER)
    press(KeyEvent.KEYCODE_BACK)
    waitForHomeShelf()
}

fun MacrobenchmarkScope.openApps() = openSectionFromMenu("Apps", MENU_ITEMS_ABOVE_APPS)

fun MacrobenchmarkScope.openSettings() = openSectionFromMenu("Settings", MENU_ITEMS_ABOVE_SETTINGS)
