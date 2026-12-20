package com.garulf.overwatch.backup

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageCleanupTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun removesOnlyTheExactBackupConfirmedByTheOwner() {
        val folder = BackupFolder(temp.root, { Instant.EPOCH }, ZoneOffset.UTC)
        val file = folder.write(folder.exportName("tv"), "one")
        val old = folder.list().single()
        file.writeText("changed")
        assertFalse(folder.remove(old))
        assertTrue(folder.remove(folder.list().single()))
        folder.write("other.json", "keep")
        assertFalse(folder.remove(folder.list().single()))
    }
}
