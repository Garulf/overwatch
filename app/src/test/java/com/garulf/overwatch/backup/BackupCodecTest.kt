package com.garulf.overwatch.backup

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {
    private val minimal = """
        {"schemaVersion": %d, "exportedAt": "2026-01-01T00:00:00Z", "device": "tv",
         "launcher": {"location": null, "unit": "CELSIUS", "lowEffects": false, "appsOrder": "A_TO_Z"},
         "profiles": []%s}
    """.trimIndent()

    @Test
    fun newerSchemaRefused() {
        assertEquals(DecodeResult.TooNew(3), BackupCodec.decode(minimal.format(3, "")))
    }

    @Test
    fun version1FileImports() {
        val result = BackupCodec.decode(minimal.format(1, ", \"secrets\": {}")) as DecodeResult.Ok
        assertNull(result.backup.integrations.plex)
    }

    @Test
    fun version3Refused() {
        assertEquals(DecodeResult.TooNew(3), BackupCodec.decode(minimal.format(3, "")))
    }

    @Test
    fun secretsDoNotAppearInToString() {
        val text = minimal.format(2, ", \"secrets\": {\"plexServerToken\": \"test-server-token\"}")
        val result = BackupCodec.decode(text) as DecodeResult.Ok
        assertFalse(result.toString().contains("test-server-token"))
    }

    @Test
    fun garbageIsInvalid() {
        assertTrue(BackupCodec.decode("not json") is DecodeResult.Invalid)
    }

    @Test
    fun unknownFieldsIgnored() {
        assertTrue(BackupCodec.decode(minimal.format(1, ", \"future\": 1")) is DecodeResult.Ok)
    }

    @Test
    fun exampleFileDecodes() {
        val root = System.getProperty("overwatch.repoRoot") ?: ".."
        val text = File(root, "docs/backup-example.json").readText()
        assertTrue(BackupCodec.decode(text) is DecodeResult.Ok)
    }
}
