package com.garulf.overwatch.games

import com.garulf.overwatch.games.ui.MORE_LIKE_THIS_IN_LIBRARY
import com.garulf.overwatch.games.ui.gameDetailRows
import com.garulf.overwatch.games.ui.gameSections
import com.garulf.overwatch.steam.ControllerSupport
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.steam.SteamStoreInfo
import com.garulf.overwatch.steam.SteamTagWeight
import com.garulf.overwatch.ui.DetailRow
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameSimilarityTest {
    private fun tags(vararg pairs: Pair<Int, Int>) = pairs.map { SteamTagWeight(it.first, it.second) }

    private fun entry(appId: Int, playtime: Int = 0) =
        GameEntry("steam:$appId", "Game $appId", SteamGame(appId, "Game $appId", playtime, 0, null), null, StreamTarget.None)

    private fun info(appId: Int, tags: List<SteamTagWeight>, developer: String = "Dev $appId", franchise: String? = null) =
        SteamStoreInfo(appId, developers = listOf(developer), franchises = listOfNotNull(franchise), tags = tags)

    @Test
    fun identicalTagMixesScoreOne() {
        assertEquals(1.0, tagCosine(tags(1 to 100, 2 to 50), tags(1 to 200, 2 to 100)), 1e-9)
    }

    @Test
    fun disjointTagsScoreZero() {
        assertEquals(0.0, tagCosine(tags(1 to 100), tags(2 to 100)), 1e-9)
        assertEquals(0.0, tagCosine(emptyList(), tags(2 to 100)), 1e-9)
    }

    @Test
    fun franchiseAndDeveloperAddBonuses() {
        val a = info(1, tags(1 to 1), developer = "Valve", franchise = "Half-Life")
        val b = info(2, tags(2 to 1), developer = "Valve", franchise = "Half-Life")
        assertEquals(0.5, gameSimilarity(a, b), 1e-9)
    }

    @Test
    fun similarGamesDropWeakMatchesAndTheGameItself() {
        val target = entry(1)
        val library = listOf(target, entry(2), entry(3), entry(4))
        val infos = mapOf(
            1 to info(1, tags(10 to 100, 11 to 100)),
            2 to info(2, tags(10 to 100, 11 to 90)),
            3 to info(3, tags(12 to 100)),
            4 to info(4, tags(10 to 100)),
        )
        assertEquals(listOf("steam:2", "steam:4"), similarGames(target, infos.getValue(1), library, infos).map { it.key })
    }

    @Test
    fun equalScoresPutTheLessPlayedFirst() {
        val target = entry(1)
        val library = listOf(target, entry(2, playtime = 500), entry(3, playtime = 5))
        val same = tags(10 to 100)
        val infos = mapOf(1 to info(1, same), 2 to info(2, same), 3 to info(3, same))
        assertEquals(listOf("steam:3", "steam:2"), similarGames(target, infos.getValue(1), library, infos).map { it.key })
    }

    @Test
    fun similarGamesAreCapped() {
        val target = entry(0)
        val library = (0..20).map { entry(it) }
        val infos = (0..20).associateWith { info(it, tags(10 to 100)) }
        assertEquals(SIMILAR_GAMES_CAP, similarGames(target, infos.getValue(0), library, infos).size)
    }

    @Test
    fun sameDeveloperNeedsTwoOtherGames() {
        val target = entry(1)
        val infos = mapOf(1 to info(1, tags(), "Valve"), 2 to info(2, tags(), "Valve"), 3 to info(3, tags(), "Valve"))
        assertEquals(listOf("steam:2", "steam:3"), gamesBySameDeveloper(target, infos.getValue(1), listOf(target, entry(2), entry(3)), infos).map { it.key })
        assertTrue(gamesBySameDeveloper(target, infos.getValue(1), listOf(target, entry(2)), infos).isEmpty())
    }

    @Test
    fun sectionsAreSimilarThenSameDeveloper() {
        val target = entry(1)
        val library = listOf(target, entry(2), entry(3), entry(4), entry(5))
        val infos = (1..3).associateWith { info(it, tags(10 to 100), "Valve") } + (4..5).associateWith { info(it, tags(), "Valve") }
        val sections = gameSections(target, infos.getValue(1), library, infos)
        assertEquals(listOf(MORE_LIKE_THIS_IN_LIBRARY, "Also by Valve"), sections.map { it.title })
        assertEquals(listOf("steam:4", "steam:5"), sections[1].entries.map { it.key })
    }

    @Test
    fun sameDeveloperRowIsCappedMostPlayedFirstAndSkipsShownGames() {
        val target = entry(0)
        val library = (0..20).map { entry(it, playtime = it) }
        val infos = (0..20).associateWith { info(it, tags(), "Valve") }
        val shown = library.subList(18, 21)
        val row = gamesBySameDeveloper(target, infos.getValue(0), library, infos, shown)
        assertEquals(SIMILAR_GAMES_CAP, row.size)
        assertEquals((17 downTo 6).map { "steam:$it" }, row.map { it.key })
    }

    @Test
    fun detailRowsUseTagNamesAndControllerSupport() {
        val store = SteamStoreInfo(
            appId = 440,
            developers = listOf("Valve"),
            publishers = listOf("Valve"),
            franchises = listOf("Team Fortress"),
            releasedAt = 1_191_999_600_000L,
            reviewPercent = 91,
            reviewLabel = "Very Positive",
            tags = tags(113 to 2216, 1663 to 2138, 3859 to 813, 1775 to 790, 99 to 1),
            controller = ControllerSupport.PARTIAL,
        )
        val names = mapOf(113 to "Free to Play", 1663 to "FPS", 3859 to "Multiplayer", 1775 to "PvP", 99 to "Hats")
        assertEquals(
            listOf(
                DetailRow("Developer", "Valve"),
                DetailRow("Publisher", "Valve"),
                DetailRow("Franchise", "Team Fortress"),
                DetailRow("Released", "10 Oct 2007"),
                DetailRow("Reviews", "91% Very Positive"),
                DetailRow("Tags", "Free to Play, FPS, Multiplayer, PvP"),
                DetailRow("Controller", "Partial"),
            ),
            gameDetailRows(store, names, ZoneOffset.UTC),
        )
    }
}
