package com.garulf.overwatch.ui.footer

import org.junit.Assert.assertEquals
import org.junit.Test

class FooterHintHostTest {
    private val host = FooterHintHost()

    private fun resolved() = host.resolved.value

    @Test
    fun withNoLayerTheDefaultsShowSelectThenBack() {
        assertEquals(listOf(FooterHint.ok("Select"), FooterHint.back("Back")), resolved())
    }

    @Test
    fun aLayerOverridesTheDefaultLabelForTheSameButton() {
        host.push(listOf(FooterHint.ok("Open")))

        assertEquals(listOf(FooterHint.ok("Open"), FooterHint.back("Back")), resolved())
    }

    @Test
    fun aHiddenEntryRemovesTheDefault() {
        host.push(listOf(FooterHint.hidden(FooterButton.Back)))

        assertEquals(listOf(FooterHint.ok("Select")), resolved())
    }

    @Test
    fun hintsFollowSteamOrderWithOkAndBackRightmost() {
        host.push(
            listOf(
                FooterHint.back("Close"),
                FooterHint.ok("Launch"),
                FooterHint(FooterButton.HoldOk, "Options"),
                FooterHint.search(),
            ),
        )

        assertEquals(
            listOf(FooterButton.Search, FooterButton.HoldOk, FooterButton.Ok, FooterButton.Back),
            resolved().map { it.button },
        )
    }

    @Test
    fun aHigherLevelCoversALowerOnePushedLater() {
        host.push(listOf(FooterHint.back("Cancel")), FooterLevel.Modal)
        host.push(listOf(FooterHint.search()))

        assertEquals(listOf(FooterHint.ok("Select"), FooterHint.back("Cancel")), resolved())
    }

    @Test
    fun onlyTheTopLayerApplies() {
        host.push(listOf(FooterHint.search(), FooterHint.hidden(FooterButton.Back)))
        host.push(listOf(FooterHint.back("Cancel")))

        assertEquals(listOf(FooterHint.ok("Select"), FooterHint.back("Cancel")), resolved())
    }

    @Test
    fun removingTheTopLayerRestoresTheOneBelow() {
        val home = host.push(listOf(FooterHint.search()))
        val menu = host.push(listOf(FooterHint.back("Close")))

        host.remove(menu)

        assertEquals(listOf(FooterHint.search(), FooterHint.ok("Select"), FooterHint.back("Back")), resolved())
        host.remove(home)
        assertEquals(listOf(FooterHint.ok("Select"), FooterHint.back("Back")), resolved())
    }

    @Test
    fun updatingALowerLayerKeepsItBelowTheTop() {
        val home = host.push(listOf(FooterHint.hidden(FooterButton.Back)))
        host.push(listOf(FooterHint.back("Close")))

        home.hints = listOf(FooterHint.back("Back"))

        assertEquals(FooterHint.back("Close"), resolved().last())
    }

    @Test
    fun focusHintsOverrideTheirLayer() {
        val apps = host.push(listOf(FooterHint.ok("Open")))

        apps.focus(token = "tile", hints = listOf(FooterHint.ok("Launch"), FooterHint(FooterButton.HoldOk, "Options")))

        assertEquals(
            listOf(FooterHint(FooterButton.HoldOk, "Options"), FooterHint.ok("Launch"), FooterHint.back("Back")),
            resolved(),
        )
    }

    @Test
    fun focusMovingBetweenSiblingsNeverLeavesTheirHintsCleared() {
        val layer = host.push(emptyList())
        layer.focus(token = "a", hints = listOf(FooterHint.ok("Play")))

        layer.focus(token = "b", hints = listOf(FooterHint.ok("Play")))
        layer.blur(token = "a")

        assertEquals(FooterHint.ok("Play"), resolved().first())
    }

    @Test
    fun blurClearsOnlyTheOwnersHints() {
        val layer = host.push(emptyList())
        layer.focus(token = "a", hints = listOf(FooterHint.ok("Play")))

        layer.blur(token = "a")

        assertEquals(FooterHint.ok("Select"), resolved().first())
    }

    @Test
    fun focusHintsOfACoveredLayerDoNotShow() {
        val home = host.push(emptyList())
        home.focus(token = "tile", hints = listOf(FooterHint.ok("Open")))

        host.push(listOf(FooterHint.back("Close")))

        assertEquals(listOf(FooterHint.ok("Select"), FooterHint.back("Close")), resolved())
    }
}
