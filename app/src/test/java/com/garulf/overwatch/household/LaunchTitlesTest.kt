package com.garulf.overwatch.household

import com.garulf.overwatch.data.PlexTitleRow
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LaunchTitlesTest {
    private val kid = ProfileId("p00000001")

    private val titles = LaunchTitles(
        appLabel = { if (it == "com.test.app") "Test App" else null },
        plexTitle = { if (it == "77") "Test Show" else null },
        steamName = { profile, appId -> if (profile == kid && appId == 440) "Team Fortress 2" else null },
        videoTitle = { if (it == "abc") "Test Video" else null },
    )

    @Test
    fun eachPrefix() = runTest {
        assertEquals("Test App", titles.of(kid, "app:com.test.app"))
        assertEquals("Test Show", titles.of(kid, "plex:77"))
        assertEquals("Team Fortress 2", titles.of(kid, "steam:440"))
        assertEquals("Test Video", titles.of(kid, "youtube:abc"))
    }

    @Test
    fun missingTitleIsNull() = runTest {
        assertNull(titles.of(kid, "app:com.gone"))
        assertNull(titles.of(kid, "plex:1"))
        assertNull(titles.of(OWNER_PROFILE, "steam:440"))
        assertNull(titles.of(kid, "youtube:none"))
    }

    @Test
    fun unknownPrefixIsNull() = runTest {
        assertNull(titles.of(kid, "web:example"))
        assertNull(titles.of(kid, "nocolon"))
        assertNull(titles.of(kid, "steam:notanumber"))
    }

    @Test
    fun episodeRowShowsTheShowTitle() {
        assertEquals("Test Show", PlexTitleRow("Test Episode", "Test Show", PlexKind.EPISODE).launchTitle())
        assertEquals("Test Movie", PlexTitleRow("Test Movie", null, PlexKind.MOVIE).launchTitle())
        assertEquals("Test Episode", PlexTitleRow("Test Episode", null, PlexKind.EPISODE).launchTitle())
    }
}
