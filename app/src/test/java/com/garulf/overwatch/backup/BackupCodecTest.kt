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

    private val stage1Example = """
{
    "schemaVersion": 1,
    "exportedAt": "2026-01-01T12:00:00Z",
    "device": "ExampleTV",
    "launcher": {
        "location": {
            "name": "Example City",
            "region": "Example Region",
            "country": "Example Country",
            "latitude": 10.5,
            "longitude": -20.25
        },
        "unit": "CELSIUS",
        "lowEffects": false,
        "appsOrder": "A_TO_Z"
    },
    "profiles": [
        {
            "id": "owner",
            "apps": [
                {
                    "packageName": "com.example.player",
                    "pinned": true,
                    "hidden": false,
                    "pinOrder": 0
                },
                {
                    "packageName": "com.example.unused",
                    "pinned": false,
                    "hidden": true,
                    "pinOrder": 0
                }
            ]
        }
    ],
    "secrets": {}
}
    """.trimIndent()

    @Test
    fun newerSchemaRefused() {
        assertEquals(
            DecodeResult.TooNew(7),
            BackupCodec.decode(minimal.format(7, "")),
        )
    }

    private val goodHash = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"

    private fun withPinHash(hash: String) =
        minimal.format(5, "").replace("\"profiles\": []", "\"profiles\": [{\"id\": \"owner\", \"apps\": [], \"pinHash\": \"$hash\"}]")

    @Test
    fun malformedPinHashRefused() {
        assertEquals(DecodeResult.Invalid("bad PIN hash"), BackupCodec.decode(withPinHash("1234")))
        assertTrue(BackupCodec.decode(withPinHash(goodHash)) is DecodeResult.Ok)
    }

    @Test
    fun hugeIterationsRefused() {
        val huge = goodHash.replace("\$10000\$", "\$50000000\$")
        assertEquals(DecodeResult.Invalid("bad PIN hash"), BackupCodec.decode(withPinHash(huge)))
    }

    @Test
    fun version4FileImports() {
        val text = minimal.format(4, ", \"integrations\": {\"plex\": null}")
            .replace("\"profiles\": []", "\"profiles\": [{\"id\": \"owner\", \"apps\": []}]")
        val section = (BackupCodec.decode(text) as DecodeResult.Ok).backup.profiles.single()
        assertNull(section.name)
        assertNull(section.pinHash)
        assertNull(section.plexUser)
    }

    @Test
    fun version2FileImports() {
        val text = minimal.format(2, ", \"integrations\": {\"plex\": null}")
        val result = BackupCodec.decode(text) as DecodeResult.Ok
        assertNull(result.backup.integrations.gameHost)
        assertNull(result.backup.secrets)
    }

    @Test
    fun version3FileImports() {
        val text = minimal.format(3, ", \"integrations\": {\"plex\": null}")
        val result = BackupCodec.decode(text) as DecodeResult.Ok
        assertEquals(emptyList<String>(), result.backup.profiles.flatMap { it.youtubeChannels })
    }

    @Test
    fun version1FileImports() {
        val result = BackupCodec.decode(stage1Example) as DecodeResult.Ok
        assertNull(result.backup.integrations.plex)
        assertEquals("owner", result.backup.profiles.single().id)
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
