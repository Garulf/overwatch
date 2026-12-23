package com.garulf.overwatch.controllers

import com.garulf.overwatch.home.AccessoryKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ControllerPairingTest {
    private val pad = NearbyDevice("A", "Xbox Wireless Controller", AccessoryKind.CONTROLLER)
    private val buds = NearbyDevice("B", "Buds", AccessoryKind.HEADPHONES)

    private class FakeRadio(
        override var isOn: Boolean = true,
        private val found: List<NearbyDevice> = emptyList(),
        private val endless: Boolean = true,
    ) : ControllerRadio {
        var rounds = 0
        var discovering = false
        var discoveringAtBond: Boolean? = null
        val bondResult = CompletableDeferred<Boolean>()
        override val connectedControllers = MutableStateFlow(setOf(1))

        override fun discover(): Flow<NearbyDevice> = flow {
            rounds++
            discovering = true
            try {
                found.forEach { emit(it) }
                if (endless) awaitCancellation()
            } finally {
                discovering = false
            }
        }

        override suspend fun bond(address: String): Boolean {
            discoveringAtBond = discovering
            return bondResult.await()
        }
    }

    private fun TestScope.pairing(radio: ControllerRadio) = ControllerPairing(radio, backgroundScope)

    private val ControllerPairing.phase get() = state.value.attempt?.phase

    @Test
    fun aDeviceIsListedOnceWithItsLatestName() = runTest {
        val radio = FakeRadio(found = listOf(pad.copy(name = ""), buds, pad))
        val pairing = pairing(radio)
        pairing.search()
        runCurrent()
        assertEquals(listOf(pad, buds), pairing.state.value.devices)
        assertTrue(pairing.state.value.searching)
    }

    @Test
    fun searchStopsAfterItsLastRound() = runTest {
        val radio = FakeRadio(found = listOf(pad), endless = false)
        val pairing = pairing(radio)
        pairing.search()
        runCurrent()
        assertEquals(SEARCH_ROUNDS, radio.rounds)
        assertFalse(pairing.state.value.searching)
        assertEquals(listOf(pad), pairing.state.value.devices)
    }

    @Test
    fun bluetoothOffIsReportedWithoutSearching() = runTest {
        val radio = FakeRadio(isOn = false)
        val pairing = pairing(radio)
        pairing.search()
        runCurrent()
        assertFalse(pairing.state.value.bluetoothOn)
        assertFalse(pairing.state.value.searching)
        assertEquals(0, radio.rounds)
    }

    @Test
    fun discoveryEndsBeforeBonding() = runTest {
        val radio = FakeRadio(found = listOf(pad))
        val pairing = pairing(radio)
        pairing.search()
        runCurrent()
        assertTrue(radio.discovering)
        pairing.pair(pad)
        runCurrent()
        assertEquals(false, radio.discoveringAtBond)
        assertEquals(PairPhase.PAIRING, pairing.phase)
        assertFalse(pairing.state.value.searching)
    }

    @Test
    fun connectedOnlyOnceANewControllerShowsUp() = runTest {
        val radio = FakeRadio()
        val pairing = pairing(radio)
        pairing.pair(pad)
        radio.bondResult.complete(true)
        runCurrent()
        assertEquals(PairPhase.CONNECTING, pairing.phase)
        radio.connectedControllers.value = setOf(1, 7)
        runCurrent()
        assertEquals(PairPhase.CONNECTED, pairing.phase)
    }

    @Test
    fun aLateControllerStillConnectsAfterTheHint() = runTest {
        val radio = FakeRadio()
        val pairing = pairing(radio)
        pairing.pair(pad)
        radio.bondResult.complete(true)
        runCurrent()
        advanceTimeBy(CONNECT_TIMEOUT.inWholeMilliseconds - 1)
        runCurrent()
        assertEquals(PairPhase.CONNECTING, pairing.phase)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(PairPhase.WAITING, pairing.phase)
        radio.connectedControllers.value = setOf(7)
        runCurrent()
        assertEquals(PairPhase.CONNECTED, pairing.phase)
    }

    @Test
    fun aRefusedBondFails() = runTest {
        val radio = FakeRadio()
        val pairing = pairing(radio)
        pairing.pair(pad)
        radio.bondResult.complete(false)
        runCurrent()
        assertEquals(PairPhase.FAILED, pairing.phase)
    }

    @Test
    fun aBondWithoutAnAnswerFails() = runTest {
        val pairing = pairing(FakeRadio())
        pairing.pair(pad)
        runCurrent()
        advanceTimeBy(BOND_TIMEOUT.inWholeMilliseconds + 1)
        runCurrent()
        assertEquals(PairPhase.FAILED, pairing.phase)
    }

    @Test
    fun aControllerThatConnectsBeforeTheBondResultCounts() = runTest {
        val radio = FakeRadio()
        val pairing = pairing(radio)
        pairing.pair(pad)
        runCurrent()
        radio.connectedControllers.value = setOf(1, 7)
        runCurrent()
        radio.bondResult.complete(false)
        runCurrent()
        assertEquals(PairPhase.CONNECTED, pairing.phase)
    }

    @Test
    fun pausingTheSearchKeepsTheAttempt() = runTest {
        val radio = FakeRadio()
        val pairing = pairing(radio)
        pairing.pair(pad)
        runCurrent()
        pairing.pauseSearch()
        radio.bondResult.complete(true)
        radio.connectedControllers.value = setOf(1, 7)
        runCurrent()
        assertEquals(PairPhase.CONNECTED, pairing.phase)
    }

    @Test
    fun searchingAgainDropsTheAttemptAndTheOldList() = runTest {
        val radio = FakeRadio(found = listOf(pad))
        val pairing = pairing(radio)
        pairing.search()
        runCurrent()
        pairing.pair(pad)
        runCurrent()
        pairing.search()
        assertEquals(PairPhase.PAIRING, pairing.phase)
        runCurrent()
        assertNull(pairing.state.value.attempt)
        assertEquals(listOf(pad), pairing.state.value.devices)
        radio.bondResult.complete(true)
        runCurrent()
        assertNull(pairing.state.value.attempt)
    }
}
