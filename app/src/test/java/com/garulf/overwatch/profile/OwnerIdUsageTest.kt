package com.garulf.overwatch.profile

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerIdUsageTest {
    private val sourceRoot = File("src/main/java/com/garulf/overwatch")

    private fun filesMentioning(name: String): List<String> {
        assertTrue("missing ${sourceRoot.absolutePath}", sourceRoot.isDirectory)
        return sourceRoot.walk()
            .filter { it.isFile && it.extension == "kt" && name in it.readText() }
            .map { it.relativeTo(sourceRoot).invariantSeparatorsPath }
            .sorted()
            .toList()
    }

    @Test
    fun ownerIdOnlyInAllowedFiles() {
        val outside = filesMentioning("OWNER_PROFILE")
            .filterNot { it.startsWith("profile/") || it == "backup/BackupService.kt" }
        assertEquals(emptyList<String>(), outside)
    }

    @Test
    fun noDefaultProfileName() {
        assertEquals(emptyList<String>(), filesMentioning("DEFAULT_PROFILE"))
    }
}
