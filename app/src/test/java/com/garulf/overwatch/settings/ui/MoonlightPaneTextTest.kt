package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.gamestream.GameHostConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoonlightPaneTextTest {
    private val host = GameHostConfig("192.168.1.20", name = "testhost")

    @Test
    fun subtitleWithoutAHost() = assertEquals("Not set up", moonlightSubtitle(null, paired = false))

    @Test
    fun subtitlePaired() = assertEquals("testhost · 192.168.1.20 · Paired", moonlightSubtitle(host, paired = true))

    @Test
    fun subtitlePairedBeforeTheNameIsKnown() =
        assertEquals("192.168.1.20 · Paired", moonlightSubtitle(GameHostConfig("192.168.1.20"), paired = true))

    @Test
    fun subtitleNotPaired() = assertEquals("192.168.1.20 · Not paired", moonlightSubtitle(host, paired = false))

    @Test
    fun wakeLineWithMac() =
        assertEquals("Wake-on-LAN: 00:11:22:33:44:55", wakeOnLanLine(host.copy(mac = "00:11:22:33:44:55")))

    @Test
    fun addressesTheClientCanReachAreAccepted() {
        listOf("10.0.0.80", " 192.168.1.20 ", "albedo", "albedo.local", "my-pc.lan", "fe80::1", "2001:db8::20", "").forEach {
            assertNull(it, gamingPcAddressError(it))
        }
    }

    @Test
    fun portsSchemesAndJunkAreRejected() {
        listOf("10.0.0.80:47989", "http://10.0.0.80", "10.0.0.256", "10.0.0", "my pc", "-pc", "pc_1", "fe80::zz", "[fe80::1]").forEach {
            assertEquals(it, "Enter an IP address or host name, with no http:// or port.", gamingPcAddressError(it))
        }
    }

    @Test
    fun wakeLineWithoutMac() = assertEquals("Wake-on-LAN: Not known yet", wakeOnLanLine(host))
}
