package com.garulf.overwatch.home

import org.junit.Assert.assertEquals
import org.junit.Test

class BackdropLayersTest {
    @Test
    fun firstImageStartsAlone() {
        assertEquals(listOf("a"), layersWithIncoming(emptyList(), "a"))
    }

    @Test
    fun outgoingLayerStaysUnderTheIncomingOne() {
        assertEquals(listOf("a", "b"), layersWithIncoming(listOf("a"), "b"))
    }

    @Test
    fun interruptedFadesNeverStackMoreThanTwoLayers() {
        var layers = emptyList<String>()
        listOf("a", "b", "c", "d", "e").forEach { layers = layersWithIncoming(layers, it) }

        assertEquals(listOf("d", "e"), layers)
    }
}
