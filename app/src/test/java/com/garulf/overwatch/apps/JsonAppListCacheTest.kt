package com.garulf.overwatch.apps

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class JsonAppListCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file get() = File(folder.root, "apps.json")
    private val apps = listOf(LaunchableApp("a", "a.Main", "A", true, 5, isGame = true), LaunchableApp("b", "b.Main", "B", false))

    @Test
    fun missingFileReadsAsNull() {
        assertNull(JsonAppListCache(file).read())
    }

    @Test
    fun listRoundTrips() {
        val cache = JsonAppListCache(file)
        cache.write(apps)
        assertEquals(apps, JsonAppListCache(file).read())
    }

    @Test
    fun olderEntriesDefaultToNonGameUntilPackageRefresh() {
        file.writeText("""[{"packageName":"b","activityName":"b.Main","label":"B","isLeanback":false}]""")
        assertEquals(listOf(apps.last()), JsonAppListCache(file).read())
    }

    @Test
    fun corruptFileIsIgnored() {
        file.writeText("{not json")
        assertNull(JsonAppListCache(file).read())
    }
}
