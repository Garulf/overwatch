package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.gamestream.GameHostConfig
import org.junit.Assert.assertEquals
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
    fun wakeLineWithoutMac() = assertEquals("Wake-on-LAN: Not known yet", wakeOnLanLine(host))
}
