package com.garulf.overwatch.ui

import androidx.compose.ui.graphics.Color
import com.garulf.overwatch.ui.theme.OverwatchColors
import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryGaugeTest {
    @Test
    fun headerUsesControllerThresholdAndQuickAccessUsesAccessoryThreshold() {
        val critical = Color(0xFFE01D79)
        assertEquals(critical, batteryFill(10, BatteryPlacement.HEADER))
        assertEquals(OverwatchColors.Green, batteryFill(11, BatteryPlacement.HEADER))
        assertEquals(critical, batteryFill(20, BatteryPlacement.ACCESSORY))
        assertEquals(OverwatchColors.Green, batteryFill(21, BatteryPlacement.ACCESSORY))
    }
}
