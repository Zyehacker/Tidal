package dev.tidal.graphine.motion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FlingValueTest {
    @Test
    fun flingDeceleratesToRest() {
        val fling = FlingValue(0f)
        fling.start(initialVelocity = 1200f)
        repeat(240) { fling.advance(1f / 60f) }
        assertTrue(fling.value > 0f)
        assertFalse(fling.isRunning)
        assertEquals(0f, fling.velocity)
    }

    @Test
    fun boundsStopWithoutEscaping() {
        val fling = FlingValue(50f)
        fling.start(initialVelocity = 1800f, minValue = 0f, maxValue = 100f, edgeRestitution = 0f)
        repeat(120) { fling.advance(1f / 60f) }
        assertEquals(100f, fling.value)
        assertEquals(0f, fling.velocity)
    }
}
