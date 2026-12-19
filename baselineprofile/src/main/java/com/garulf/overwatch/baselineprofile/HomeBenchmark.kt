package com.garulf.overwatch.baselineprofile

import android.view.KeyEvent
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Use an unlocked TV test profile with a baseline profile installed and at least nine Recent items.
 * Return from Android Settings by default, or pass returnAppPackage for another installed TV app.
 */
@RunWith(AndroidJUnit4::class)
class HomeBenchmark {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test
    fun returnHomeFromAnotherApp() {
        var pid = 0
        rule.measureRepeated(
            packageName = targetPackage,
            metrics = listOf(StartupTimingMetric(), FrameTimingMetric()),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
            // Android calls a return to the same live activity HOT. WARM clears the task.
            startupMode = StartupMode.HOT,
            iterations = 10,
            setupBlock = {
                startOverwatch()
                waitForHomeShelf(0)
                check(device.pressDPadRight())
                waitForHomeShelf(1)
                pid = launcherPid()
                launchExternalApp()
            },
        ) {
            startOverwatch(returnHome = true)
            waitForHomeShelf(0)
            check(launcherPid() == pid) { "Overwatch restarted during the handoff" }
        }
    }

    @Test
    fun rapidRecentNavigation() = rule.measureRepeated(
        packageName = targetPackage,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        iterations = 10,
        setupBlock = {
            startOverwatch()
            waitForHomeShelf(0)
            device.waitForIdle()
        },
    ) {
        rapidDpad(KeyEvent.KEYCODE_DPAD_RIGHT)
        waitForHomeShelf(NAVIGATION_STEPS)
        rapidDpad(KeyEvent.KEYCODE_DPAD_LEFT)
        waitForHomeShelf(0)
    }
}
