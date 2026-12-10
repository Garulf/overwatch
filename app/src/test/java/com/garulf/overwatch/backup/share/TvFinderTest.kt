package com.garulf.overwatch.backup.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvFinderTest {
    private val ownId = "0123456789abcdef"

    private fun tv(service: String, id: String?, name: String = service.removePrefix("Overwatch ")) =
        FoundTv(service, name, "192.168.0.20", 8080, id)

    @Test
    fun ownIdExcluded() {
        val other = tv("Overwatch Test TV", "ffffffffffffffff")
        val own = tv("Overwatch Test TV (2)", ownId)
        val merged = mergeFound(mergeFound(emptyList(), own, ownId), other, ownId)
        assertEquals(listOf(other), merged)
    }

    @Test
    fun sameModelOtherTvFound() {
        val other = tv("Overwatch Test TV (2)", "ffffffffffffffff")
        assertEquals(listOf(other), mergeFound(emptyList(), other, ownId))
    }

    @Test
    fun replacesSameServiceName() {
        val first = tv("Overwatch Den", "1111111111111111")
        val moved = first.copy(host = "192.168.0.99")
        assertEquals(listOf(moved), mergeFound(listOf(first), moved, ownId))
    }

    @Test
    fun sortsByName() {
        val b = tv("Overwatch Bedroom", "1111111111111111")
        val a = tv("Overwatch Attic", "2222222222222222")
        assertEquals(listOf(a, b), mergeFound(listOf(b), a, ownId))
    }

    @Test
    fun serviceNameTruncated() {
        assertEquals(63, shareServiceName("x".repeat(100)).length)
        assertEquals("Overwatch Test TV", shareServiceName("Test TV"))
    }

    @Test
    fun serviceNameTruncatedByUtf8BytesWithoutSplittingCharacters() {
        val accented = shareServiceName("\u00e9".repeat(100))
        assertEquals(62, accented.toByteArray(Charsets.UTF_8).size)
        assertEquals("Overwatch " + "\u00e9".repeat(26), accented)
        val emoji = shareServiceName("\ud83d\udcfa".repeat(30))
        assertEquals("Overwatch " + "\ud83d\udcfa".repeat(13), emoji)
        assertTrue(emoji.toByteArray(Charsets.UTF_8).size <= 63)
    }
}
