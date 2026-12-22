package com.garulf.overwatch.stream

import android.media.MediaFormat
import com.limelight.binding.video.VendorLowLatency
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VendorLowLatencyTest {
    @Test
    fun `recognizes low latency switches however the vendor spells them`() {
        listOf(
            "vendor.rtc-ext-dec-low-latency.enable",
            "vendor.low-latency.enable",
            "vendor.example.lowlatency.value",
            "vendor.example-dec-low_latency-mode.enable",
        ).forEach { assertTrue(it, VendorLowLatency.isSwitch(it, MediaFormat.TYPE_INTEGER)) }
    }

    @Test
    fun `leaves other parameters alone`() {
        listOf(
            "vendor.example-dec-picture-order.enable",
            "vendor.example-low-latency.frame-count",
            "low-latency",
        ).forEach { assertFalse(it, VendorLowLatency.isSwitch(it, MediaFormat.TYPE_INTEGER)) }
    }

    @Test
    fun `leaves parameters that are not integers alone`() {
        assertFalse(VendorLowLatency.isSwitch("vendor.low-latency.enable", MediaFormat.TYPE_STRING))
    }
}
