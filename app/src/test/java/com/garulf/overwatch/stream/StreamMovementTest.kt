package com.garulf.overwatch.stream

import android.view.InputDevice
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StreamMovementTest {
    @Test
    fun `adds up every mouse sample in one event`() {
        val event = mouseMove(3f).apply {
            addBatch(1, arrayOf(movedBy(4f)), 0)
            addBatch(2, arrayOf(movedBy(-1.4f)), 0)
        }
        assertEquals(6, event.movement(MotionEvent.AXIS_RELATIVE_X))
    }

    @Test
    fun `reads an event with a single sample`() {
        assertEquals(3, mouseMove(3f).movement(MotionEvent.AXIS_RELATIVE_X))
    }

    private fun movedBy(x: Float) = PointerCoords().apply { setAxisValue(MotionEvent.AXIS_RELATIVE_X, x) }

    private fun mouseMove(x: Float): MotionEvent = MotionEvent.obtain(
        0, 0, MotionEvent.ACTION_MOVE, 1, arrayOf(PointerProperties().apply { id = 0 }), arrayOf(movedBy(x)),
        0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE_RELATIVE, 0,
    )
}
