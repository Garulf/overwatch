package com.garulf.overwatch.backup.share

import java.security.SecureRandom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DeviceIdentityTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun createsSixteenHexDigitsAndKeepsThem() {
        val file = tmp.newFolder("nobackup").resolve("device_id")
        val first = DeviceIdentity(file, SecureRandom()).id()
        assertTrue(Regex("[0-9a-f]{16}").matches(first))
        assertEquals(first, DeviceIdentity(file, SecureRandom()).id())
    }

    @Test
    fun replacesAGarbledFile() {
        val file = tmp.newFile("device_id").apply { writeText("nope") }
        assertTrue(Regex("[0-9a-f]{16}").matches(DeviceIdentity(file, SecureRandom()).id()))
    }
}
