package com.garulf.overwatch.status

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusPolicyTest {
    private val settings = StatusSettings(enabled = true)
    private val policy = StatusPolicy()
    private val door = Indicator("door", "Door", "lock", -1, "locked")
    private val alarm = door.copy(id = "alarm", title = "Alarm")
    private val movie = Scene(playing = true)
    private val open = door.copy(state = "unlocked")

    @Test fun initialSyncAndRepeatedUpdatesDoNotRevealOrExtend() {
        fun at(time: Long, vararg items: Indicator) =
            policy.evaluate(settings, movie, items.toList(), time).indicators
        assertTrue(at(0, door, alarm).isEmpty())
        assertEquals(setOf("door"), at(500, open, alarm))
        val active = alarm.copy(color = 123)
        assertEquals(setOf("door", "alarm"), at(4000, open, active))
        assertEquals(setOf("alarm"), at(5500, open, active))
        assertTrue(at(9000, open, active).isEmpty())
    }

    @Test fun blocksCancelChangesAndUpdateTheBaselineEvenForAlwaysVisibleItems() {
        val config = settings.copy(excluded = setOf("private"), visibility = mapOf(SystemItem.CLOCK to Visibility.ALWAYS))
        fun at(scene: Scene, item: Indicator) = policy.evaluate(config, scene, listOf(item), 1)
        at(movie, door)
        assertEquals(setOf("door"), at(movie, open).indicators)
        assertTrue(at(movie.copy(foreground = "private"), open).empty)
        assertEquals(VisibleItems(system = setOf(SystemItem.CLOCK)), at(movie, open))
        assertTrue(at(movie.copy(blocked = true), door).empty)
        assertTrue(at(movie, door).indicators.isEmpty())
    }

    @Test fun gamesAndMoviesShareRulesAndOverridesAreIndependentOfTitles() {
        val config = settings.copy(
            visibility = mapOf(SystemItem.WEATHER to Visibility.NEVER),
            overrides = mapOf("door" to IndicatorOptions(showChanges = false), "alarm" to IndicatorOptions(hideOnMedia = false)),
        )
        val normal = policy.evaluate(config, Scene(), listOf(door, alarm), 0)
        assertEquals(SystemItem.entries.toSet() - SystemItem.WEATHER, normal.system)
        for (scene in listOf(movie, Scene(game = true))) {
            assertEquals(VisibleItems(setOf("alarm")), policy.evaluate(config, scene, listOf(open, alarm), 50))
        }
        assertEquals(normal, policy.evaluate(config, Scene(), listOf(open, alarm), 100))
    }

    @Test fun changingASettingDoesNotRevealAnItemAndDurationIsConfigurable() {
        val config = settings.copy(seconds = 10, overrides = mapOf("door" to IndicatorOptions(showTitle = false)))
        policy.evaluate(settings, movie, listOf(door), 0)
        assertTrue(policy.evaluate(config, movie, listOf(door), 1).empty)
        policy.evaluate(config, movie, listOf(open), 2)
        assertEquals(setOf("door"), policy.evaluate(config, movie, listOf(open), 10001).indicators)
        assertTrue(policy.evaluate(config, movie, listOf(open), 10002).empty)
    }

    @Test fun configuredOrderKeepsNewItemsAndRemovesDuplicates() {
        val config = settings.copy(indicatorOrder = listOf("alarm"), systemOrder = listOf(SystemItem.CLOCK, SystemItem.CLOCK))
        assertEquals(listOf(alarm, door), config.ordered(listOf(door, alarm)))
        assertEquals(SystemItem.entries.toList(), config.systemItems)
    }

    @Test fun savedOrderGainsNewItemsBesideTheirDefaultNeighbours() {
        val saved = listOf(SystemItem.CLOCK, SystemItem.WEATHER, SystemItem.NETWORK, SystemItem.NOTIFICATIONS)
        assertEquals(
            listOf(
                SystemItem.SEARCH, SystemItem.REMOTE, SystemItem.UPDATE, SystemItem.CLOCK, SystemItem.PROFILE,
                SystemItem.WEATHER, SystemItem.NETWORK, SystemItem.NOTIFICATIONS,
            ),
            settings.copy(systemOrder = saved).systemItems,
        )
    }

    @Test fun defaultOrderMatchesTheTopBar() {
        assertEquals(
            listOf(
                SystemItem.SEARCH, SystemItem.REMOTE, SystemItem.UPDATE, SystemItem.NOTIFICATIONS, SystemItem.NETWORK,
                SystemItem.WEATHER, SystemItem.CLOCK, SystemItem.PROFILE,
            ),
            settings.systemItems,
        )
    }

    @Test fun savedOrderGetsUpdateItem() {
        val saved = listOf(
            SystemItem.CLOCK, SystemItem.SEARCH, SystemItem.REMOTE, SystemItem.NOTIFICATIONS,
            SystemItem.NETWORK, SystemItem.WEATHER, SystemItem.PROFILE,
        )
        assertEquals(
            listOf(
                SystemItem.CLOCK, SystemItem.SEARCH, SystemItem.REMOTE, SystemItem.UPDATE, SystemItem.NOTIFICATIONS,
                SystemItem.NETWORK, SystemItem.WEATHER, SystemItem.PROFILE,
            ),
            withNewItems(saved),
        )
    }

    @Test fun updateItemFollowsTheOtherSystemItems() {
        assertTrue(SystemItem.UPDATE in policy.evaluate(settings, Scene(), emptyList(), 0).system)
        assertEquals("Update", SystemItem.UPDATE.label)
    }

    @Test fun everythingShowsEachIndicatorAndSystemItemEvenWhenTheBarIsOff() {
        val all = VisibleItems.everything(listOf(door, alarm))
        assertEquals(setOf("door", "alarm"), all.indicators)
        assertEquals(SystemItem.entries.toSet(), all.system)
    }
}
