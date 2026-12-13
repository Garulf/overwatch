package com.garulf.overwatch.gamestream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GameStreamXmlTest {
    private fun fixture(name: String) =
        checkNotNull(javaClass.getResource("/gamestream/$name")) { "missing $name" }.readText()

    @Test
    fun parsesServerInfoFree() {
        val info = parseServerInfo(fixture("serverinfo-free.xml"))
        assertEquals("testhost", info.hostname)
        assertEquals("11111111-2222-3333-4444-555555555555", info.uniqueId)
        assertEquals("7.1.431.-1", info.appVersion)
        assertEquals(47984, info.httpsPort)
        assertEquals("00:11:22:33:44:55", info.mac)
        assertFalse(info.paired)
        assertNull(info.currentGame)
    }

    @Test
    fun busyHasCurrentGameAndPaired() {
        val info = parseServerInfo(fixture("serverinfo-busy.xml"))
        assertEquals("2", info.currentGame)
        assertTrue(info.paired)
    }

    @Test
    fun emptyMacIsNull() {
        assertNull(parseServerInfo(fixture("serverinfo-busy.xml")).mac)
        val zero = fixture("serverinfo-free.xml").replace("00:11:22:33:44:55", "00:00:00:00:00:00")
        assertNull(parseServerInfo(zero).mac)
    }

    @Test
    fun majorVersionSeven() {
        assertEquals(7, parseServerInfo(fixture("serverinfo-free.xml")).majorVersion)
    }

    @Test
    fun parsesAppList() {
        val apps = parseAppList(fixture("applist.xml"))
        assertEquals(listOf("1", "2", "3", "4"), apps.map { it.appId })
        assertEquals(listOf("Steam", "Portal 2", "Desktop", "Café Ünïcode"), apps.map { it.title })
        assertEquals(listOf(false, true, false, true), apps.map { it.hdr })
    }

    @Test
    fun non200Throws() {
        try {
            parseServerInfo(fixture("error-401.xml"))
            fail("expected GameStreamStatusException")
        } catch (e: GameStreamStatusException) {
            assertEquals(401, e.code)
        }
    }

    @Test
    fun escapedTitles() {
        val xml = """<root status_code="200"><App><AppTitle>Fire &amp; Ice</AppTitle><ID>9</ID></App></root>"""
        assertEquals("Fire & Ice", parseAppList(xml).single().title)
    }

    @Test
    fun parsesPairResponse() {
        val xml = """<root status_code="200"><paired>1</paired><plaincert>ABCD</plaincert></root>"""
        val response = parsePair(xml)
        assertTrue(response.paired)
        assertEquals("ABCD", response.fields["plaincert"])
    }

    @Test
    fun doctypeIsRejected() {
        val xml = """<!DOCTYPE root [<!ENTITY x "y">]><root status_code="200"><hostname>&x;</hostname></root>"""
        try {
            parseServerInfo(xml)
            fail("expected a parse failure")
        } catch (_: java.io.IOException) {
        }
    }

    @Test
    fun cancelReadsWhetherTheHostStopped() {
        assertTrue(parseCancel("""<root status_code="200"><cancel>1</cancel></root>"""))
        assertFalse(parseCancel("""<root status_code="200"><cancel>0</cancel></root>"""))
    }

    @Test
    fun cancelRefusedByStatusIsAStatusError() {
        try {
            parseCancel("""<root status_code="503" status_message="busy"/>""")
            fail("expected a status error")
        } catch (e: GameStreamStatusException) {
            assertEquals(503, e.code)
        }
    }
}
